package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/** Lists served by stand-ins for TikTok's servers. No TikTok classes, account or network. */
public class OrderedListTest {
    private static final long BIRTH = 1_560_000_000_000L, NOW = 1_790_000_000_000L;
    private static final int COUNT = 20;

    /** Videos are numbers; the biggest one is the newest. */
    private abstract static class Server implements OrderedList.Source {
        final List<Long> newestFirst;
        final HashSet<Long> hidden = new HashSet<>();
        int requests, failures;

        Server(List<Long> videos) {
            newestFirst = new ArrayList<>(videos);
            newestFirst.sort(Collections.reverseOrder());
        }

        @Override public String id(Object item) { return item.toString(); }

        @Override public OrderedList.Page load(long cursor, int count) throws Exception {
            requests++;
            if (failures > 0) {
                failures--;
                throw new IOException("offline");
            }
            return page(cursor, count);
        }

        abstract OrderedList.Page page(long cursor, int count);

        OrderedList.Page cut(int from, int count, long next) {
            List<Long> items = new ArrayList<>();
            int to = Math.min(newestFirst.size(), from + count);
            for (int i = from; i < to; i++) if (!hidden.contains(newestFirst.get(i))) items.add(newestFirst.get(i));
            return new OrderedList.Page(items, to < newestFirst.size(), next);
        }

        List<Long> oldestFirst() {
            List<Long> all = new ArrayList<>(newestFirst);
            all.removeAll(hidden);
            Collections.reverse(all);
            return all;
        }
    }

    /** The cursor is the time of the last video served. */
    private static class Times extends Server {
        Times(List<Long> videos) { super(videos); }

        @Override OrderedList.Page page(long cursor, int count) {
            int from = 0;
            if (cursor > 0) while (from < newestFirst.size() && newestFirst.get(from) >= cursor) from++;
            int to = Math.min(newestFirst.size(), from + count);
            return cut(from, count, to > from ? newestFirst.get(to - 1) : 0);
        }
    }

    /** The cursor is the number of videos served so far. */
    private static class Offsets extends Server {
        Offsets(List<Long> videos) { super(videos); }

        @Override OrderedList.Page page(long cursor, int count) {
            return cut((int) Math.min(cursor, newestFirst.size()), count, cursor + count);
        }
    }

    /** The cursor is a ticket; one that was not given out leads nowhere. */
    private static class Tickets extends Server {
        final int answer;

        Tickets(List<Long> videos, int answer) {
            super(videos);
            this.answer = answer;
        }

        static long ticket(int from) { return 2_000_000_000_000L - (from * 7_919L % 10_007) * 100_000_007L; }

        @Override OrderedList.Page page(long cursor, int count) {
            int from = -1;
            if (cursor == 0) from = 0;
            for (int i = COUNT; from < 0 && i < newestFirst.size(); i += COUNT) if (ticket(i) == cursor) from = i;
            if (from >= 0) return cut(from, COUNT, ticket(from + COUNT));
            if (answer == 0) return new OrderedList.Page(null, false, 0);
            return answer == 1 ? new OrderedList.Page(null, true, 0) : cut(0, COUNT, ticket(COUNT));
        }
    }

    private static final long[] NO_MARKS = {};

    private static OrderedList list(Server server, int order, long birth, long... marks) {
        return new OrderedList(server, order, COUNT, birth, NOW, marks, new Random(7));
    }

    private static List<Long> all(OrderedList list) throws Exception {
        List<Long> out = new ArrayList<>();
        for (int calls = 0; ; calls++) {
            assertTrue("never ends", calls < 20_000);
            OrderedList.Batch batch;
            try {
                batch = list.next();
            } catch (OrderedList.StillSearching goOn) {
                continue;
            }
            for (Object item : batch.items) out.add((Long) item);
            if (!batch.more) return out;
            assertFalse("an empty page may only be the last one", batch.items.isEmpty());
        }
    }

    private static List<Long> videos(int size) {
        List<Long> videos = new ArrayList<>();
        for (int i = 1; i <= size; i++) videos.add((long) i);
        return videos;
    }

    /** Likes come in bursts with quiet months between them. */
    private static List<Long> likes(Random random, int size) {
        TreeSet<Long> times = new TreeSet<>();
        long time = BIRTH + (long) (random.nextDouble() * (NOW - BIRTH) / 2);
        while (times.size() < size) {
            long left = NOW - time;
            double kind = random.nextDouble();
            time += 1 + (long) (random.nextDouble() * (kind < 0.7 ? 60_000L : kind < 0.97 ? 86_400_000L : left / 6));
            if (time >= NOW) time = BIRTH + (long) (random.nextDouble() * (NOW - BIRTH));
            times.add(time);
        }
        return new ArrayList<>(times);
    }

    @Test public void shortListsAreTurnedAroundWithoutFurtherRequests() throws Exception {
        for (int size : new int[]{0, 1, 2, 19, 20}) {
            for (Server server : new Server[]{new Times(likes(new Random(size), size)), new Offsets(videos(size))}) {
                assertEquals(server.oldestFirst(), all(list(server, OrderedList.OLDEST, BIRTH)));
                assertTrue(size + " needed " + server.requests, server.requests <= (size <= COUNT / 2 ? 1 : 3));
            }
        }
    }

    @Test public void positionsAreReadFromTheEnd() throws Exception {
        for (int size : new int[]{21, 39, 40, 41, 60, 99, 100, 101, 399, 400, 401, 5_000}) {
            Server server = new Offsets(videos(size));
            OrderedList list = list(server, OrderedList.OLDEST, 0);
            OrderedList.Batch first = list.next();
            assertEquals((Object) 1L, first.items.get(0));
            assertTrue(size + " needed " + server.requests, server.requests <= 14);
            List<Long> rest = all(list);
            assertEquals(server.oldestFirst().size(), first.items.size() + rest.size());
            assertEquals((Object) (long) size, rest.isEmpty() ? first.items.get(first.items.size() - 1) : rest.get(rest.size() - 1));
        }
    }

    @Test public void timesAreClimbedFromTheOldestVideo() throws Exception {
        Random random = new Random(11);
        for (int size : new int[]{21, 45, 200, 3_000}) {
            Server server = new Times(likes(random, size));
            assertEquals(server.oldestFirst(), all(list(server, OrderedList.OLDEST, BIRTH)));
        }
    }

    @Test public void anyListComesOutCompleteAndInOrder() throws Exception {
        for (int seed = 0; seed < 1_500; seed++) {
            Random random = new Random(seed);
            int size = random.nextInt(seed % 50 == 0 ? 2_000 : 260);
            Server server = random.nextBoolean() ? new Times(likes(random, size)) : new Offsets(videos(size));
            // Deleted and private videos leave gaps, sometimes whole empty pages.
            double share = random.nextInt(3) * 0.3;
            for (long video : server.newestFirst) if (random.nextDouble() < share) server.hidden.add(video);
            long birth = random.nextBoolean() ? BIRTH : 0;
            // Whatever was noted earlier: it only says where to look first.
            long[] marks = new long[random.nextInt(4) != 0 ? 0 : 1 + random.nextInt(30)];
            for (int i = 0; i < marks.length; i++) {
                marks[i] = random.nextInt(20) == 0 ? random.nextLong() : server instanceof Offsets ? random.nextInt(400)
                        : BIRTH + (long) (random.nextDouble() * (NOW - BIRTH));
            }
            if (random.nextBoolean()) Arrays.sort(marks);
            assertEquals("seed " + seed, server.oldestFirst(), all(list(server, OrderedList.OLDEST, birth, marks)));
        }
    }

    @Test public void theFirstScreenNeedsFewRequestsAndTheNextTimeFewer() throws Exception {
        int all = 0;
        for (int seed = 0; seed < 200; seed++) {
            Server server = new Times(likes(new Random(seed), 1_500));
            OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
            assertEquals(server.oldestFirst().get(0), list.next().items.get(0));
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 25);
            all += server.requests;
            for (int page = 0; page < 5; page++) list.next();

            server.requests = 0;
            OrderedList again = list(server, OrderedList.OLDEST, BIRTH, list.marks());
            assertEquals(server.oldestFirst().get(0), again.next().items.get(0));
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 3);
        }
        assertTrue("on average " + all / 200.0, all <= 200 * 15);

        Server reposts = new Offsets(videos(3_333));
        OrderedList list = list(reposts, OrderedList.OLDEST, 0);
        list.next();
        reposts.requests = 0;
        // Three more reposts since then.
        reposts.newestFirst.addAll(0, Arrays.asList(3_336L, 3_335L, 3_334L));
        assertEquals((Object) 1L, list(reposts, OrderedList.OLDEST, 0, list.marks()).next().items.get(0));
        assertTrue("" + reposts.requests, reposts.requests <= 5);
    }

    /** Hardly anything for years, then thousands: the shape of a list that was hard to climb. */
    private static List<Long> late(Random random) {
        TreeSet<Long> times = new TreeSet<>();
        for (int i = 0; i < 10; i++) times.add(BIRTH + (long) (random.nextDouble() * 0.8 * (NOW - BIRTH)));
        while (times.size() < 4_000) times.add(NOW - (long) (random.nextDouble() * 0.2 * (NOW - BIRTH)));
        return new ArrayList<>(times);
    }

    @Test public void aFewOldVideosAreShownBeforeTheOthersAreFound() throws Exception {
        for (int seed = 0; seed < 100; seed++) {
            Server server = new Times(late(new Random(seed)));
            OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
            List<Object> shown = new ArrayList<>(list.next().items);
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 5);
            while (shown.size() < 30) shown.addAll(list.next().items);
            assertEquals("seed " + seed, server.oldestFirst().subList(0, shown.size()), shown);
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 25);
        }
    }

    @Test public void theNextReadingFollowsTheMarks() throws Exception {
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            Server server = new Times(seed % 2 == 0 ? late(random) : likes(random, 1_000));
            // Videos that are gone still take their place in the pages.
            for (long video : server.newestFirst) if (random.nextInt(100) < seed % 4 * 7) server.hidden.add(video);
            OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
            all(list);
            long[] marks = list.marks();
            assertTrue(marks.length > 40 && marks.length <= 200);
            for (int i = 1; i < marks.length; i++) assertTrue(marks[i - 1] < marks[i]);

            // Some videos have come, others have gone.
            for (int i = 0; i < 30; i++) server.newestFirst.add(0, NOW + i);
            for (int i = 0; i < 30; i++) server.newestFirst.remove(30 + random.nextInt(server.newestFirst.size() - 30));
            server.requests = 0;
            OrderedList again = list(server, OrderedList.OLDEST, BIRTH, marks);
            List<Object> shown = new ArrayList<>(again.next().items);
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 3 && shown.size() >= 10);
            while (shown.size() < 400) shown.addAll(again.next().items);
            assertEquals("seed " + seed, server.oldestFirst().subList(0, shown.size()), shown);
            assertTrue("seed " + seed + ": " + server.requests + " for " + shown.size(), server.requests <= shown.size() / 8);
            // What was not read yet stays noted.
            assertEquals(marks[marks.length - 1], again.marks()[again.marks().length - 1]);
        }
    }

    @Test public void nothingIsAskedBelowTheUnitOfTheCursors() throws Exception {
        for (int seed = 0; seed < 60; seed++) {
            for (long unit : new long[]{1, 1_000, 1_000_000}) {
                List<Long> times = new ArrayList<>();
                for (long time : likes(new Random(seed), 300)) times.add(time * 1_000 / unit);
                long floor = 1_388_534_400_000L * 1_000 / unit;
                Server server = new Times(new ArrayList<>(new TreeSet<>(times))) {
                    @Override OrderedList.Page page(long cursor, int count) {
                        // TikTok takes a smaller number for another unit and serves the newest videos.
                        assertTrue("asked for " + cursor, cursor == 0 || cursor >= floor);
                        return super.page(cursor, count);
                    }
                };
                long birth = seed % 3 == 0 ? 0 : seed % 3 == 1 ? BIRTH : NOW - 1_000_000_000L;
                assertEquals("seed " + seed, server.oldestFirst(), all(list(server, OrderedList.OLDEST, birth)));
                assertEquals("seed " + seed, server.newestFirst.size(), all(list(server, OrderedList.SHUFFLE, birth)).size());
            }
        }
    }

    @Test public void aListThatShrankIsStillReadFromItsEnd() throws Exception {
        for (int size : new int[]{25, 200, 1_000}) {
            for (long mark : new long[]{20, 1_000, 4_000, 90_000}) {
                Server server = new Offsets(videos(size));
                assertEquals(size + " with " + mark, server.oldestFirst(), all(list(server, OrderedList.OLDEST, 0, mark)));
            }
        }
    }

    @Test public void unknownCursorsAreWalkedToTheEnd() throws Exception {
        for (int answer = 0; answer < 3; answer++) {
            for (int size : new int[]{21, 60, 250, 1_000}) {
                Server server = new Tickets(videos(size), answer);
                assertEquals(answer + " with " + size, server.oldestFirst(), all(list(server, OrderedList.OLDEST, BIRTH)));
            }
        }
    }

    @Test public void aLongWalkGoesOnInTheNextCall() throws Exception {
        Server server = new Tickets(videos(3_000), 0);
        OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
        assertThrows(OrderedList.StillSearching.class, list::next);
        int asked = server.requests;
        assertThrows(OrderedList.StillSearching.class, list::next);
        assertTrue(server.requests > asked);
        assertEquals((Object) 1L, list.next().items.get(0));
    }

    @Test public void aFailedRequestIsRepeatedWithoutLosingVideos() throws Exception {
        for (int seed = 0; seed < 150; seed++) {
            Random random = new Random(seed);
            Server server = seed % 3 == 0 ? new Times(likes(random, 300))
                    : seed % 3 == 1 ? new Offsets(videos(300)) : new Tickets(videos(300), seed % 2);
            OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
            List<Long> out = new ArrayList<>();
            boolean more = true;
            while (more) {
                if (random.nextInt(3) == 0) server.failures = 1;
                try {
                    OrderedList.Batch batch = list.next();
                    for (Object item : batch.items) out.add((Long) item);
                    more = batch.more;
                } catch (IOException offline) {
                    assertEquals("offline", offline.getMessage());
                }
            }
            assertEquals("seed " + seed, server.oldestFirst(), out);
        }
    }

    @Test public void shuffledPositionsHoldEveryVideoOnce() throws Exception {
        for (int size : new int[]{5, 20, 21, 100, 777}) {
            Server server = new Offsets(videos(size));
            List<Long> mixed = all(list(server, OrderedList.SHUFFLE, 0));
            assertEquals(size, mixed.size());
            assertEquals(new HashSet<>(server.newestFirst), new HashSet<>(mixed));
            if (size > 20) {
                List<Long> start = mixed.subList(0, 12);
                assertNotEquals(server.newestFirst.subList(0, 12), start);
                assertNotEquals(server.oldestFirst().subList(0, 12), start);
            }
        }
    }

    @Test public void shuffledTimesHoldEveryVideoOnce() throws Exception {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed);
            int size = random.nextInt(900);
            Server server = new Times(likes(random, size));
            for (long video : server.newestFirst) if (seed % 3 == 0 && random.nextDouble() < 0.4) server.hidden.add(video);
            List<Long> mixed = all(new OrderedList(server, OrderedList.SHUFFLE, COUNT, seed % 2 == 0 ? BIRTH : 0, NOW, NO_MARKS, random));
            assertEquals("seed " + seed, server.oldestFirst().size(), mixed.size());
            assertEquals("seed " + seed, new HashSet<>(server.oldestFirst()), new HashSet<>(mixed));
        }
    }

    @Test public void shuffleStartsWithVideosFromDifferentPlaces() throws Exception {
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            Server server = seed % 2 == 0 ? new Times(likes(random, 2_000)) : new Offsets(videos(2_000));
            List<Object> start = new OrderedList(server, OrderedList.SHUFFLE, COUNT, BIRTH, NOW, NO_MARKS, random).next().items;
            assertTrue(start.size() >= 15);
            assertTrue("seed " + seed + ": " + server.requests, server.requests <= 18);
            HashSet<Integer> pages = new HashSet<>();
            for (Object video : start) pages.add(server.newestFirst.indexOf(video) / COUNT);
            assertTrue("seed " + seed + ": " + pages, pages.size() >= 3);
        }
    }
    @Test public void deletedVideosAtTheOldEndAreSkipped() throws Exception {
        for (int gone : new int[]{1, 5, 19, 20, 21, 70}) {
            for (int size : new int[]{80, 150, 900}) {
                for (Server server : new Server[]{new Times(likes(new Random(size + gone), size)), new Offsets(videos(size))}) {
                    server.hidden.addAll(server.newestFirst.subList(size - gone, size));
                    for (int order : new int[]{OrderedList.OLDEST, OrderedList.SHUFFLE}) {
                        List<Long> all = all(list(server, order, BIRTH));
                        if (order == OrderedList.SHUFFLE) Collections.sort(all);
                        assertEquals(gone + " of " + size, server.oldestFirst(), all);
                    }
                }
            }
        }
    }

    @Test public void idsAndSecondsWorkLikeTimes() throws Exception {
        for (int seed = 0; seed < 100; seed++) {
            Random random = new Random(seed);
            List<Long> seconds = new ArrayList<>(), micros = new ArrayList<>(), ids = new ArrayList<>();
            for (long time : new TreeSet<>(likes(random, 700))) {
                if (seconds.isEmpty() || seconds.get(seconds.size() - 1) != time / 1_000) seconds.add(time / 1_000);
                micros.add(time * 1_000 + ids.size() % 1_000);
                ids.add((time / 1_000 << 32) + ids.size());
            }
            for (List<Long> videos : Arrays.asList(seconds, micros, ids)) {
                Server server = new Times(videos);
                OrderedList list = list(server, OrderedList.OLDEST, BIRTH);
                assertEquals(server.oldestFirst().get(0), list.next().items.get(0));
                assertTrue("seed " + seed + ": " + server.requests, server.requests <= 30);
                assertEquals(server.oldestFirst(), all(list(server, OrderedList.OLDEST, BIRTH)));
            }
        }
    }

    @Test public void aListCanBeginAtADate() throws Exception {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed);
            Server server = new Times(likes(random, 1 + random.nextInt(600)));
            long date = BIRTH + (long) (random.nextDouble() * (NOW - BIRTH));
            List<Long> newest = all(new OrderedList(server, OrderedList.NEWEST, COUNT, BIRTH, NOW, NO_MARKS, random).from(date));
            List<Long> oldest = all(new OrderedList(server, OrderedList.OLDEST, COUNT, BIRTH, NOW, NO_MARKS, random).from(date));
            List<Long> before = new ArrayList<>(server.newestFirst), after = server.oldestFirst();
            before.removeIf(video -> video >= date);
            after.removeIf(video -> video < date);
            // A list that comes as one page has no cursor, so there is no telling when its videos were liked.
            int size = server.newestFirst.size();
            assertEquals("seed " + seed, size > COUNT ? before : server.newestFirst, newest);
            assertEquals("seed " + seed, size > COUNT / 2 ? after : server.oldestFirst(), oldest);
        }
        // Positions have no dates.
        Server server = new Offsets(videos(100));
        assertEquals(server.newestFirst, all(list(server, OrderedList.NEWEST, BIRTH).from(NOW - 1_000_000)));
        assertEquals(server.oldestFirst(), all(list(server, OrderedList.OLDEST, BIRTH).from(NOW - 1_000_000)));
    }

    @Test public void onlyVideosThatAreLookedForComeOut() throws Exception {
        for (int order : new int[]{OrderedList.NEWEST, OrderedList.OLDEST, OrderedList.SHUFFLE}) {
            for (int rare : new int[]{3, 40, 5_000}) {
                for (int kind = 0; kind < 3; kind++) {
                    Server server = kind == 0 ? new Offsets(videos(900)) : kind == 1 ? new Times(likes(new Random(rare), 900)) : new Tickets(videos(900), 0);
                    HashSet<Long> wanted = new HashSet<>();
                    for (int i = rare / 2; i < 900; i += rare) wanted.add(server.newestFirst.get(i));
                    OrderedList.Source search = new OrderedList.Source() {
                        @Override public OrderedList.Page load(long cursor, int count) throws Exception { return server.load(cursor, count); }

                        @Override public String id(Object item) { return server.id(item); }

                        @Override public boolean wanted(Object item) { return wanted.contains((Long) item); }
                    };
                    List<Long> found = all(new OrderedList(search, order, COUNT, BIRTH, NOW, NO_MARKS, new Random(5)));
                    List<Long> expected = order == OrderedList.NEWEST ? new ArrayList<>(server.newestFirst) : server.oldestFirst();
                    expected.removeIf(video -> !wanted.contains(video));
                    if (order == OrderedList.SHUFFLE) Collections.sort(found);
                    assertEquals(order + " " + rare + " " + kind, expected, found);
                }
            }
        }
    }

    @Test public void aSearchShowsTheFirstMatchesEarly() throws Exception {
        Server server = new Times(likes(new Random(1), 2_000));
        OrderedList.Source search = new OrderedList.Source() {
            @Override public OrderedList.Page load(long cursor, int count) throws Exception { return server.load(cursor, count); }

            @Override public String id(Object item) { return server.id(item); }

            @Override public boolean wanted(Object item) { return server.newestFirst.indexOf(item) % 90 == 30; }
        };
        OrderedList.Batch first = new OrderedList(search, OrderedList.NEWEST, COUNT, BIRTH, NOW, NO_MARKS, new Random(5)).next();
        assertEquals(server.newestFirst.get(30), first.items.get(0));
        assertTrue(first.more);
        assertTrue("" + server.requests, server.requests <= 7);
    }

    @Test public void aListWithoutUsableCursorsIsRefused() {
        OrderedList.Source broken = new OrderedList.Source() {
            @Override public OrderedList.Page load(long cursor, int count) {
                return new OrderedList.Page(Collections.singletonList("1"), true, 0);
            }

            @Override public String id(Object item) { return (String) item; }
        };
        assertThrows(IOException.class, () -> new OrderedList(broken, OrderedList.OLDEST, 20, 0, NOW, NO_MARKS, new Random(1)).next());
    }
}
