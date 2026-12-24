package com.golda.patchertiktok;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * One of the user's lists in another order. TikTok serves liked, saved and reposted videos newest
 * first, a page at a time, and has no request for the other end. This reads the same pages and
 * hands them out oldest first or mixed, from a date on, or only the videos that are looked for. It
 * knows nothing about TikTok; {@link ListOrder} supplies the pages.
 *
 * How the old end is reached depends on what the cursors of the list are:
 * <ul>
 * <li>positions (12, 24, 36…): the end is found by doubling and halving, then read backwards;
 * <li>moments (when a video was liked or saved): the list can be entered at any time, so it is
 * climbed from its oldest page, or random moments are drawn;
 * <li>anything else: the list is walked to its end once, remembering the cursors.
 * </ul>
 */
final class OrderedList {
    static final int NEWEST = 0, OLDEST = 1, SHUFFLE = 2;

    /** A first cursor up to this counts videos; times and ids are far above it. */
    private static final long LARGEST_POSITION = 1_000;
    /** Requests one call may make; a longer search goes on in the next call. */
    private static final int REQUESTS = 60;
    /** Requests after which a call hands out what it has: at first, later on. */
    private static final int HASTE = 3, PATIENCE = 6;
    /** A shuffled list is dealt from this many videos, read from different places. */
    private static final int POOL = 60;
    /** … or at least from this many places. */
    private static final int PLACES = 3;
    private static final int KEPT_PAGES = 10;
    private static final int MAX_PAGES = 2_000;
    private static final int MAX_MARKS = 200;
    /** 2014, before TikTok and musical.ly. */
    private static final long EARLIEST_MS = 1_388_534_400_000L;
    private static final long DAY_MS = 86_400_000L;
    private static final List<Object> NOTHING = Collections.emptyList();

    /** A page as TikTok serves it, newest first. */
    static final class Page {
        final List<?> items;
        final boolean more;
        /** The cursor of the page after this one. */
        final long next;

        Page(List<?> items, boolean more, long next) {
            this.items = items == null ? NOTHING : items;
            this.more = more;
            this.next = next;
        }
    }

    interface Source {
        /** The page at {@code cursor}; 0 is the newest one. */
        Page load(long cursor, int count) throws Exception;

        String id(Object item);

        /** Whether the video is looked for; the others are left out. */
        default boolean wanted(Object item) { return true; }
    }

    /** The next videos in the wanted order. */
    static final class Batch {
        final List<Object> items;
        final boolean more;

        Batch(List<Object> items, boolean more) {
            this.items = items;
            this.more = more;
        }
    }

    /** The old end is still being looked for. Nothing is lost: the next call goes on from here. */
    static final class StillSearching extends IOException {
        StillSearching() { super("still looking for the oldest video"); }
    }

    /** One way of getting around in the list. A step makes at most one request. */
    private interface Reader {
        String name();

        boolean done();

        /** Videos that are next in order, or none yet. A failed step changes nothing. */
        List<Object> step() throws Exception;
    }

    private final Source source;
    private final int order;
    private final int count;
    private final long birthMs;
    private final long nowMs;
    private final Random random;
    /** Every video read so far, so that none is handed out twice. */
    private final Set<String> known = new HashSet<>();
    private final List<Object> ready = new ArrayList<>();
    /** Where pages joined in an earlier reading, and in this one. */
    private long[] marks;
    private final List<Long> joins = new ArrayList<>();
    private int sinceJoin;
    private boolean started;
    private long startMs;
    private int requests;
    private Boolean dated;
    private Reader reader;

    /**
     * @param count   videos per page
     * @param birthMs when the account was created, 0 if unknown: nothing in the list is older
     * @param marks   {@link #marks()} of an earlier reading of this list, or nothing
     */
    OrderedList(Source source, int order, int count, long birthMs, long nowMs, long[] marks, Random random) {
        this.source = source;
        this.order = order;
        this.count = Math.max(2, count);
        this.birthMs = birthMs;
        this.nowMs = nowMs;
        this.marks = marks;
        this.random = random;
    }

    /**
     * Begins at a moment instead of at an end of the list: with the videos before it, or, oldest
     * first, with those after it. Lists without times ignore it, and so does a shuffle.
     */
    OrderedList from(long ms) {
        startMs = ms;
        return this;
    }

    /**
     * Cursors that read the list from its old end on without looking for it; the next reading
     * starts with them. Nothing is added at that end, so they stay right.
     */
    synchronized long[] marks() {
        if (startMs != 0 || joins.isEmpty()) return marks.clone();
        List<Long> all = new ArrayList<>(joins);
        for (long mark : marks) if (mark > all.get(all.size() - 1) && reader instanceof Moments) all.add(mark);
        long[] out = new long[Math.min(MAX_MARKS, all.size())];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i);
        return out;
    }

    /** For the log: how the list is read and what it cost so far. */
    synchronized String describe() {
        return (reader == null ? "unopened" : reader.name()) + ", requests=" + requests + ", videos=" + known.size();
    }

    /** Whether the list is kept by time, so that it can begin {@link #from} a date; null if one page did not tell. */
    synchronized Boolean dated() { return dated; }

    /**
     * The next videos: enough for the first screen, later at least half a page, fewer when they are
     * hard to find. An empty batch is always the last one.
     */
    synchronized Batch next() throws Exception {
        int asked = requests;
        if (reader == null) reader = open();
        int enough = started ? count / 2 : count * 3 / 4;
        int wanted = order == SHUFFLE ? POOL : enough;
        int patience = started ? PATIENCE : HASTE;
        int pages = 0;
        try {
            while (ready.size() < wanted && !reader.done()) {
                if (requests - asked >= REQUESTS) throw new StillSearching();
                if (!ready.isEmpty() && requests - asked >= patience && (order != SHUFFLE || pages >= PLACES)) break;
                List<Object> items = reader.step();
                if (!items.isEmpty()) pages++;
                for (Object item : items) {
                    String id = source.id(item);
                    if ((id == null || known.add(id)) && source.wanted(item)) ready.add(item);
                }
            }
        } catch (Exception error) {
            // Hand out what is there; the failed request is repeated by the next call.
            if (ready.isEmpty()) throw error;
        }
        started = true;
        if (order == SHUFFLE) Collections.shuffle(ready, random);
        List<Object> part = order == SHUFFLE ? ready.subList(Math.max(0, ready.size() - enough), ready.size()) : ready;
        List<Object> out = new ArrayList<>(part);
        part.clear();
        return new Batch(out, !ready.isEmpty() || !reader.done());
    }

    private Reader open() throws Exception {
        long at = order == OLDEST && startMs == 0 && marks.length > 0 ? marks[0] : 0;
        if (at > 0) {
            // The old end is where it was the last time.
            Page oldest = load(at, count);
            boolean position = at <= LARGEST_POSITION * count;
            boolean fits = !oldest.more ? !oldest.items.isEmpty() : position ? oldest.next == at + count : oldest.next > 0 && oldest.next < at;
            if (fits && (position || cursorAt(nowMs, at) > 0)) {
                dated = !position;
                return position ? new Positions(at, oldest) : new Moments(at, oldest);
            }
            marks = new long[0];
        }
        // The old end needs no more than a glance at the new one.
        Page first = load(0, order == OLDEST ? Math.max(2, count / 2) : count);
        if (first.more && first.next <= 0) throw new IOException("the list gives no cursor");
        if (first.more) dated = cursorAt(nowMs, first.next) > 0;
        if (order == NEWEST) return new Forward(first);
        if (!first.more) return new Moments(0, first);
        if (first.next <= LARGEST_POSITION) return new Positions(0, null);
        if (!dated) return new Walk();
        return order == SHUFFLE ? new Draws(first) : new Moments(0, first);
    }

    private Page load(long cursor, int size) throws Exception {
        requests++;
        Page page = source.load(cursor, size);
        if (page == null) throw new IOException("no page");
        return page;
    }

    private static List<Object> reversed(List<?> items) {
        List<Object> copy = new ArrayList<>(items);
        Collections.reverse(copy);
        return copy;
    }

    private int fresh(List<?> items) {
        int fresh = 0;
        for (Object item : items) if (!known.contains(source.id(item))) fresh++;
        return fresh;
    }

    /** TikTok's own order, for a search or from a date on. */
    private final class Forward implements Reader {
        private Page page;
        private long at;
        private boolean ended;
        private final Set<Long> visited = new HashSet<>();

        Forward(Page first) {
            if (startMs > 0 && Boolean.TRUE.equals(dated)) at = cursorAt(startMs, first.next);
            else page = first;
        }

        @Override public String name() { return "newest first"; }

        @Override public boolean done() { return ended; }

        @Override public List<Object> step() throws Exception {
            Page now = page == null ? load(at, count) : page;
            page = null;
            ended = !now.more || !visited.add(now.next) || visited.size() > MAX_PAGES;
            at = now.next;
            return new ArrayList<>(now.items);
        }
    }

    // ---- positions -------------------------------------------------------------------------

    /** Cursors are positions counted from the newest video. */
    private final class Positions implements Reader {
        /** A page read here says that more follows. */
        private long before;
        /** A page read here says that nothing follows; -1 until there is one. */
        private long last = -1;
        private Page tail;
        /** Everything from here on is handed out; -1 while the end of the list is unknown. */
        private long end = -1;
        private long stride = count;
        private List<Integer> slices;

        /** @param page the page at {@code at}, where the list ended the last time, or null */
        Positions(long at, Page page) {
            if (page != null) found(at, page);
        }

        @Override public String name() { return "positions"; }

        @Override public boolean done() { return slices != null ? slices.isEmpty() : end == 0; }

        @Override public List<Object> step() throws Exception {
            if (end < 0) {
                long at = last < 0 ? before + stride : before + (last - before) / 2;
                Page page = load(at, count);
                if (last < 0) stride *= 4;
                found(at, page);
                return NOTHING;
            }
            if (slices != null) {
                Page page = load((long) slices.get(slices.size() - 1) * count, count);
                slices.remove(slices.size() - 1);
                return new ArrayList<>(page.items);
            }
            if (tail != null) {
                List<Object> items = reversed(tail.items);
                tail = null;
                end = last;
                return items;
            }
            long from = Math.max(0, end - count);
            Page page = load(from, (int) (end - from));
            end = from;
            return reversed(page.items);
        }

        private void found(long at, Page page) {
            if (page.more) {
                before = at;
            } else {
                last = at;
                tail = page;
            }
            // Videos and no more of them: this is the last page. An empty page may lie past the end.
            boolean ends = !page.more && !page.items.isEmpty() || last >= 0 && last - before <= count;
            if (!ends) return;
            joins.clear();
            if (last > 0) joins.add(last);
            end = last + count;
            if (order != SHUFFLE) return;
            slices = new ArrayList<>();
            for (int slice = 0; (long) slice * count < end; slice++) slices.add(slice);
            Collections.shuffle(slices, random);
        }
    }

    // ---- moments ---------------------------------------------------------------------------

    /** A page that was read: every video from one moment up to another, newest first. */
    private static final class Span {
        final long from, to;
        final List<?> items;
        /** The videos TikTok counts: those that are gone still take their place in a page. */
        final int size;

        Span(long from, long to, List<?> items, int size) {
            this.from = from;
            this.to = to;
            this.items = items;
            this.size = size;
        }
    }

    /**
     * A page holds the videos before its cursor, whichever moment that is. The list is climbed: the
     * next page upwards is one that reaches down to what is known already. A page that does not is
     * kept, its turn comes later. People save three videos in a year and then a hundred in a week,
     * so where nothing is known the time is halved; where there is a pace, it is followed.
     */
    private final class Moments implements Reader {
        /** Pages to go up with one step: at first one, so that something can be shown, later two, the second fills the gap. */
        private static final double FIRST_STRIDE = 1, STRIDE = 1.75;

        /** Everything before this moment is known. */
        private long low;
        /** Pages from later on, the oldest on top; the time between them is unread. */
        private final ArrayDeque<Span> above = new ArrayDeque<>();
        /** The present, and the first moment that makes sense, as cursors. */
        private long now, earliest;
        /** The list said that nothing is older than {@link #low}; before that it is a guess. */
        private boolean bottom;
        /** No video was found below {@link #low}, the list only said so. */
        private boolean barren = true;
        /** A place to look at once more, as another page told something else about it. */
        private long doubt;
        /** The videos right before the wanted start are still unknown. */
        private boolean fence;
        /** The time a full page takes hereabouts; 0 if none was seen. */
        private double pageWidth;
        /** The last request was a step upwards; the videos it found and the time they took, then with those before. */
        private boolean climbed;
        private double found, width, foundLately, widthLately;

        /** @param at the end of {@code page} if it was the oldest one the last time, 0 if it is the newest */
        Moments(long at, Page page) {
            above.push(new Span(page.more ? page.next : 0, at > 0 ? at : Long.MAX_VALUE, page.items, page.more ? count : page.items.size()));
            long sample = at > 0 ? at : page.next;
            if (at > 0 || page.more) {
                now = cursorAt(nowMs, sample);
                earliest = cursorAt(EARLIEST_MS, sample);
            }
            bottom = !page.more;
            if (bottom) return;
            long birth = cursorAt(Math.max(EARLIEST_MS, birthMs - DAY_MS), sample);
            low = birth < page.next ? birth : earliest;
            if (at > 0) return;
            seen(now - page.next, Math.max(2, count / 2));
            if (startMs <= 0) return;
            low = cursorAt(startMs, page.next);
            bottom = fence = true;
        }

        @Override public String name() { return "moments"; }

        @Override public boolean done() { return low == Long.MAX_VALUE; }

        @Override public List<Object> step() throws Exception {
            if (fence) {
                // Pages will reach back over the start. No video tells when it was liked, so the
                // ones before it have to be known by then.
                Page page = load(low, count);
                for (Object item : page.items) known.add(source.id(item));
                fence = barren = false;
                if (page.more && page.next < low) climb(count, low - page.next);
                return NOTHING;
            }
            if (doubt > 0) {
                Page page = load(doubt, count);
                if (page.more || !page.items.isEmpty()) return walkInstead();
                doubt = 0;
                return NOTHING;
            }
            Span next = above.peek();
            if (next != null && next.from <= low) {
                above.pop();
                join(next);
                barren &= next.items.isEmpty();
                low = next.to;
                return reversed(next.items);
            }
            long high = next == null ? Math.max(now, low + 1) : next.from;
            long at = target(high);
            // Halving a stretch is about its length, the videos in the page matter less.
            int size = at == high || climbed || isMark(at) ? count : Math.max(2, count / 2);
            boolean newest = next == null && at == high;
            Page page = load(newest ? 0 : at, size);
            if (newest) at = Long.MAX_VALUE;
            if (page.more && (page.next <= 0 || page.next >= at)) return walkInstead();
            boolean reaches = !page.more || page.next <= low;
            if (page.more) seen((newest ? now : at) - page.next, size);
            if (!page.more) {
                bottom = true;
            } else if (reaches && !bottom) {
                // Older than the account, or than TikTok: the guess was wrong.
                low = page.next > earliest ? earliest : 0;
                reaches = false;
            } else if (reaches && barren) {
                doubt = page.next;
            }
            if (reaches) climb(fresh(page.items), (newest ? now : at) - low);
            else climbed = false;
            above.push(new Span(reaches ? low : page.next, at, page.items, page.more ? size : page.items.size()));
            return NOTHING;
        }

        /** Where to read next, up to {@code high}. */
        private long target(long high) {
            for (long mark : marks) {
                if (mark <= low) continue;
                if (mark < high) return mark;
                break;
            }
            // Hardly anything was below the first mark.
            if (marks.length > 0 && high <= marks[0]) return high;
            long gap = high - low;
            // Little is missing.
            if (low < earliest || gap / 1.5 <= pageWidth) return high;
            if (climbed) {
                // A burst of likes says little about the time after it, so go by the calmer times too.
                double stride = started ? STRIDE : FIRST_STRIDE;
                double few = STRIDE * count / 8;
                double pace = Math.sqrt(Math.max(found, few) / width * Math.max(foundLately, few) / widthLately);
                double step = stride * count / pace;
                if (step <= gap / 2.0) return low + Math.max(1, (long) step);
                // Quiet up to here. That may go on to the busy time above.
                if (found < count / 4.0 && gap / 64.0 <= pageWidth) return high;
            }
            return low + Math.max(1, gap / 2);
        }

        private boolean isMark(long at) {
            for (long mark : marks) if (mark == at) return true;
            return false;
        }

        private void climb(int videos, long time) {
            climbed = true;
            found = videos;
            width = Math.max(1, time);
            foundLately = foundLately / 2 + found;
            widthLately = widthLately / 2 + width;
        }

        /** Remembers how much time a page of {@code size} videos took, whatever a single burst says. */
        private void seen(long time, int size) {
            double full = Math.max(1, time) * (double) count / size;
            pageWidth = pageWidth == 0 ? full : Math.sqrt(pageWidth * full);
        }

        /** Notes where the page ended. Small ones will be read as one the next time. */
        private void join(Span span) {
            if (span.to == Long.MAX_VALUE) return;
            int seen = span.items.size();
            int videos = seen == 0 ? span.size : (fresh(span.items) * span.size + seen - 1) / seen;
            if (!joins.isEmpty() && (sinceJoin == 0 || sinceJoin + videos < count)) joins.remove(joins.size() - 1);
            else sinceJoin = 0;
            sinceJoin += videos;
            joins.add(span.to);
        }
    }

    /** Random places of a list that is kept by time, until every part of it was read once. */
    private final class Draws implements Reader {
        /** Time that was not read yet, and how many videos a unit of it holds at both of its ends. */
        private final class Gap {
            final long low, high;
            final double below, above;

            Gap(long low, long high, double below, double above) {
                this.low = low;
                this.high = high;
                this.below = below;
                this.above = above;
            }

            double videos() { return (below + above) / 2 * (high - low); }

            /** A moment that is as likely as there may be videos around it. */
            long moment() {
                if (low < earliest || below + above <= 0 || videos() <= count) return high;
                double place = random.nextDouble(), slope = above - below;
                double at = Math.abs(slope) < (above + below) / 1_000 ? place
                        : (Math.sqrt(below * below + place * slope * (above + below)) - below) / slope;
                return Math.min(high, low + 1 + (long) (at * (high - low - 1)));
            }
        }

        private final List<Gap> gaps = new ArrayList<>();
        private final long floor, earliest;
        /** The newest page is already here. It gets its share of the draw like the others. */
        private Page newest;

        Draws(Page first) {
            newest = first;
            earliest = cursorAt(EARLIEST_MS, first.next);
            long birth = cursorAt(Math.max(EARLIEST_MS, birthMs - DAY_MS), first.next);
            floor = birth < first.next ? birth : earliest;
            long now = cursorAt(nowMs, first.next);
            gaps.add(new Gap(floor, first.next, 0, count / (double) Math.max(1, now - first.next)));
        }

        @Override public String name() { return "draws"; }

        @Override public boolean done() { return newest == null && gaps.isEmpty(); }

        @Override public List<Object> step() throws Exception {
            Gap gap = draw();
            if (gap == null) {
                List<Object> items = new ArrayList<>(newest.items);
                newest = null;
                return items;
            }
            long at = gap.moment();
            Page page = load(at, count);
            if (page.more && (page.next >= at || page.next <= 0)) return walkInstead();
            gaps.remove(gap);
            boolean reaches = !page.more || page.next <= gap.low;
            long from = reaches ? gap.low : page.next;
            double rate = page.more ? count / (double) (at - page.next) : page.items.size() / (double) Math.max(1, at - from);
            if (at < gap.high) gaps.add(new Gap(at, gap.high, rate, gap.above));
            if (!reaches) gaps.add(new Gap(gap.low, from, gap.below, rate));
            // Older than the account.
            else if (page.more && gap.low == floor && page.next < floor) gaps.add(new Gap(0, page.next, 0, rate));
            return new ArrayList<>(page.items);
        }

        /** One of the gaps, or null for the newest page. */
        private Gap draw() {
            double all = newest == null ? 0 : newest.items.size() + 1;
            for (Gap gap : gaps) all += gap.videos() + 1;
            double place = random.nextDouble() * all;
            for (Gap gap : gaps) {
                place -= gap.videos() + 1;
                if (place < 0) return gap;
            }
            return newest == null ? gaps.get(gaps.size() - 1) : null;
        }
    }

    /** The cursors are not what they looked like. Videos that were handed out are not repeated. */
    private List<Object> walkInstead() {
        reader = new Walk();
        dated = false;
        joins.clear();
        marks = new long[0];
        return NOTHING;
    }

    /** The cursor of a moment, in the unit {@code sample} is in: s, ms, µs, or an id made of it; 0 if in none. */
    private static long cursorAt(long ms, long sample) {
        long seconds = EARLIEST_MS / 1_000;
        if (sample >= seconds && sample < 4 * seconds) return ms / 1_000;
        if (sample >= EARLIEST_MS && sample < 4 * EARLIEST_MS) return ms;
        if (sample >= EARLIEST_MS * 1_000 && sample < 4 * EARLIEST_MS * 1_000) return ms * 1_000;
        if (sample >>> 32 >= seconds) return ms / 1_000 << 32;
        return 0;
    }

    // ---- anything else ---------------------------------------------------------------------

    /** Cursors that mean nothing to us: walk to the end, then go back page by page. */
    private final class Walk implements Reader {
        private final List<Long> cursors = new ArrayList<>();
        /** The last pages, so that turning around at the end costs nothing. */
        private final Map<Long, Page> recent = new LinkedHashMap<>();
        private long at;
        private boolean ended;

        @Override public String name() { return "walk"; }

        @Override public boolean done() { return ended && cursors.isEmpty(); }

        @Override public List<Object> step() throws Exception {
            if (!ended) {
                Page page = load(at, count);
                cursors.add(at);
                recent.put(at, page);
                if (recent.size() > KEPT_PAGES) recent.remove(recent.keySet().iterator().next());
                ended = !page.more || cursors.contains(page.next) || cursors.size() >= MAX_PAGES;
                at = page.next;
                return NOTHING;
            }
            int index = order == SHUFFLE ? random.nextInt(cursors.size()) : cursors.size() - 1;
            long cursor = cursors.get(index);
            Page page = recent.get(cursor);
            if (page == null) page = load(cursor, count);
            recent.remove(cursor);
            cursors.remove(index);
            return reversed(page.items);
        }
    }
}