package com.golda.patchertiktok;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.widget.Toast;

import com.golda.patchertiktok.I18n.S;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * The user's own liked, saved and reposted videos oldest first or mixed, from a date on, or only
 * those that match some words. TikTok's tabs stay as they are, only the pages they load are put
 * together differently by {@link OrderedList}; the next video after one opened from the grid is the
 * next one there too.
 *
 * Liked and saved videos are loaded by the model behind every profile grid: one method gets a page
 * on a background thread and returns it as a FeedItemList. Reposts come from UpvoteApi as a
 * reactive stream. Our own requests go through the same two methods, marked by {@link #RAW}. When
 * something is not as expected, the list loads the way TikTok does it.
 */
final class ListOrder {
    private static final String FEED_LIST = "com.ss.android.ugc.aweme.feed.model.FeedItemList";
    private static final String UPVOTE_API = "com.ss.android.ugc.aweme.upvote.api.UpvoteApi";
    private static final String REPOST_TAB = "com.ss.android.ugc.aweme.upvote.detail.reposttab.RepostListViewModel";
    private static final String[] GRID_MARKS = {"handleData. LOAD_MORE_TO_TARGET. data size:", "fillFirstRow. newData size:"};
    private static final String FILE = "tiktokpatchxposed_lists";
    /** Cursors of our own pages, with the session and the page in them; TikTok hands them back for the page after. */
    private static final long OURS = 7_000_000_000_000_000_000L;
    private static final int PAGE_BITS = 24;
    private static final int PAGE = 20;
    /** From this request on, one page of ours loads at the pace of a scrolling user. */
    private static final int HURRY = 15;
    private static final long PAUSE_MS = 150L;
    private static final long NOTICE_MS = 2_500L;
    private static final long PATIENCE_MS = 120_000L;
    /** On an answer of a grid: the {@link Asked} it belongs to. On a repost tab: its latest refresh. */
    private static final String ASKED = "list order asked";

    /** The names of the orders of {@link OrderedList}. */
    static final S[] ORDERS = {S.ORDER_NEWEST, S.ORDER_OLDEST, S.ORDER_SHUFFLE};

    enum Kind {
        LIKED(Prefs.LIKED_ORDER, 1, S.LIKED_VIDEOS), SAVED(Prefs.SAVED_ORDER, 4, S.SAVED_VIDEOS),
        REPOSTS(Prefs.REPOSTS_ORDER, -1, S.REPOSTED_VIDEOS);

        final String key;
        /** TikTok's number of the grid; reposts have a screen of their own. */
        final int grid;
        final S title;
        /** Lists of this kind that are being put in order right now. */
        final AtomicInteger loading = new AtomicInteger();
        /** What is looked for and the day to begin with. Both last until TikTok is closed. */
        volatile String words = "";
        volatile long fromMs;

        Kind(String key, int grid, S title) {
            this.key = key;
            this.grid = grid;
            this.title = title;
        }

        int order() {
            long order = Prefs.number(key);
            return order == OrderedList.OLDEST || order == OrderedList.SHUFFLE ? (int) order : OrderedList.NEWEST;
        }

        /** As TikTok loads it. */
        boolean plain() { return order() == OrderedList.NEWEST && words.isEmpty() && fromMs == 0; }

        String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Set while one of our own requests is on its way through the hooked methods. */
    private static final ThreadLocal<Boolean> RAW = new ThreadLocal<>();
    /** What the grid is asking for right now. */
    private static final ThreadLocal<Asked> ASKING = new ThreadLocal<>();
    /** The repost tab that is asking right now. */
    private static final ThreadLocal<Object> REPOST_CALLER = new ThreadLocal<>();
    /** The session each grid model or repost tab shows. It lives as long as one of them does. */
    private static final Map<Object, Session> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());
    /** The same sessions by number: a video opened from a grid goes on with its list in a model of its own. */
    private static final Map<Integer, WeakReference<Session>> NUMBERED = new ConcurrentHashMap<>();
    private static final AtomicInteger NUMBER = new AtomicInteger();
    /** Grids of the user's own lists with the request that fills them, and the repost tabs. */
    private static final Map<Object, Object[]> GRIDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> TABS = Collections.synchronizedMap(new WeakHashMap<>());
    private static Context app;
    private static ClassLoader loader;

    private ListOrder() { }

    static void install(Application application, ClassLoader classes) {
        app = application;
        loader = classes;
        boolean grids = false, reposts = false;
        try {
            grids = hookGrids();
        } catch (LinkageError | RuntimeException error) {
            RuntimeLog.log("list order: " + error);
        }
        try {
            reposts = hookReposts();
        } catch (LinkageError | RuntimeException error) {
            RuntimeLog.log("list order: " + error);
        }
        if (!grids) RuntimeLog.log("list order: grid of liked and saved videos not found");
        if (!reposts) RuntimeLog.log("list order: repost list not found");
        int tabs = ListOrderBar.install(classes);
        RuntimeLog.log("list order: tabs=" + tabs + (tabs < 3 ? ", a tab was not found" : ""));
    }

    // ---- what the user chose ---------------------------------------------------------------

    /** The choice applies from the next time the list loads; this makes it load now. */
    static void changed(Kind kind) {
        ListOrderBar.refresh();
        new Handler(Looper.getMainLooper()).post(Safe.run("list order", () -> {
            if (kind == Kind.REPOSTS) {
                String owner = owner();
                for (Object tab : new ArrayList<>(TABS.keySet())) {
                    if (owner != null && mentions(tab, owner)) invoke(tab, "manualListRefresh");
                }
                return;
            }
            Map<Object, Object[]> grids;
            synchronized (GRIDS) {
                grids = new HashMap<>(GRIDS);
            }
            grids.values().removeIf(args -> !Integer.valueOf(kind.grid).equals(args[3]));
            if (grids.isEmpty()) RuntimeLog.log("list order: no " + kind.id() + " list to load again");
            for (Map.Entry<Object, Object[]> grid : grids.entrySet()) {
                Object[] args = grid.getValue().clone();
                args[1] = false;
                invoke(grid.getKey(), "sendRequest", (Object) args);
            }
        }));
    }

    /** Whether the list is kept by time and can begin at a date, as far as is known. */
    static boolean dated(Kind kind) { return notes().getBoolean(kind.id() + "_dated", kind != Kind.REPOSTS); }

    /** Whether a tab of a profile belongs to the user's own one. */
    static boolean mine(Object tab) {
        String owner = owner();
        return owner != null && mentions(tab, owner);
    }

    /** Runs {@code request} past the hooks here, for whoever needs a list as TikTok has it. */
    static <T> T raw(Callable<T> request) throws Exception {
        Boolean before = RAW.get();
        RAW.set(Boolean.TRUE);
        try {
            return request.call();
        } finally {
            if (before == null) RAW.remove();
        }
    }

    private static String owner() {
        try {
            String owner = RepostCleaner.owner(loader);
            return owner == null || owner.isEmpty() || "0".equals(owner) ? null : owner;
        } catch (Exception error) {
            return null;
        }
    }

    // ---- liked and saved -------------------------------------------------------------------

    private static boolean hookGrids() {
        Class<?> page = Hooks.findClass(FEED_LIST, loader);
        if (page == null) return false;
        for (String mark : GRID_MARKS) {
            for (String name : Discovery.classesUsing(mark)) {
                Class<?> model = Hooks.findClass(name, loader);
                Method load = model == null ? null : pageLoader(model, page);
                if (load == null) continue;
                load.setAccessible(true);
                Hooks.hook(load, new Hooks.Hook() {
                    @Override protected void before(Hooks.Call call) {
                        if (RAW.get() != null) return;
                        Asked asked = new Asked(GRIDS.get(call.thisObject));
                        ASKING.set(asked);
                        grid(call, load, asked);
                    }

                    @Override protected void after(Hooks.Call call) {
                        if (RAW.get() != null) return;
                        Object answer = call.hasThrowable() ? call.getThrowable() : call.getResult();
                        if (answer != null) Hooks.setExtra(answer, ASKED, ASKING.get());
                        ASKING.remove();
                    }
                });
                Hooks.hookAll(model, "sendRequest", new Hooks.Hook() {
                    @Override protected void before(Hooks.Call call) { remember(call); }
                });
                Hooks.hookAll(model, "handleMsg", new Hooks.Hook() {
                    @Override protected void before(Hooks.Call call) {
                        if (call.args[0] instanceof Message && late(call.thisObject, ((Message) call.args[0]).obj)) call.setResult(null);
                    }
                });
                return true;
            }
        }
        return false;
    }

    /** page(mayBeCached, user, list, minCursor, maxCursor, count, secUser, …) */
    private static Method pageLoader(Class<?> model, Class<?> page) {
        Class<?>[] start = {boolean.class, String.class, int.class, long.class, long.class, int.class, String.class};
        Method found = null;
        for (Method method : Reflect.methods(model)) {
            if (method.getReturnType() != page || Modifier.isStatic(method.getModifiers()) || !starts(method, start)) continue;
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    private static boolean starts(Method method, Class<?>... start) {
        Class<?>[] types = method.getParameterTypes();
        if (types.length < start.length) return false;
        for (int i = 0; i < start.length; i++) if (types[i] != start[i]) return false;
        return true;
    }

    /** sendRequest(what, cached, user, list, …), where 1 is a refresh. */
    private static void remember(Hooks.Call call) {
        if (call.args.length != 1 || !(call.args[0] instanceof Object[])) return;
        Object[] args = (Object[]) call.args[0];
        if (args.length < 5 || !Integer.valueOf(1).equals(args[0]) || !(args[3] instanceof Integer)) return;
        Kind kind = kind((Integer) args[3]);
        if (kind != null && mine(kind, args[2])) GRIDS.put(call.thisObject, args.clone());
        else GRIDS.remove(call.thisObject);
    }

    /** One page a grid asked for. */
    private static final class Asked {
        /** The refresh that filled the grid by then. */
        final Object[] refresh;
        /** Whether the page comes from a session. */
        volatile boolean ours;

        Asked(Object[] refresh) { this.refresh = refresh; }

        /** The grid was told to begin again after this. */
        boolean outdated(Object model) { return refresh != null && refresh != GRIDS.get(model); }
    }

    /**
     * Whether an answer was asked for before the grid began again with another list. TikTok would
     * show it as a part of that one.
     */
    private static boolean late(Object model, Object answer) {
        Asked asked = answer == null ? null : (Asked) Hooks.getExtra(answer, ASKED);
        if (asked == null || !asked.outdated(model)) return false;
        Object[] now = GRIDS.get(model);
        Kind kind = now == null ? null : kind((Integer) now[3]);
        return asked.ours || kind != null && !kind.plain();
    }

    private static Kind kind(int grid) {
        return grid == Kind.LIKED.grid ? Kind.LIKED : grid == Kind.SAVED.grid ? Kind.SAVED : null;
    }

    /** Only the user sees their saved videos; liked ones can be somebody else's. */
    private static boolean mine(Kind kind, Object user) {
        return kind == Kind.SAVED || user != null && user.equals(owner());
    }

    private static void grid(Hooks.Call call, Method load, Asked asked) {
        Object[] args = call.args;
        Kind kind = kind((Integer) args[2]);
        if (kind == null) return;
        // TikTok begins with 0 and goes on with the cursor of the page before.
        long cursor = (Long) args[4];
        boolean ours = cursor >= OURS;
        if (!ours && cursor != 0) return;
        Session session = ours ? numbered(cursor) : null;
        long index = session == null ? 0 : cursor - OURS & (1L << PAGE_BITS) - 1;
        if (session == null && !kind.plain() && mine(kind, args[1])) {
            session = unfinished(call.thisObject, kind);
            if (session == null) session = new Grid(kind, owner(), call.thisObject, load, args);
        }
        asked.ours = session != null;
        // Too late already: the list the grid is waiting for stays the one it shows.
        if (!asked.outdated(call.thisObject)) show(call.thisObject, session);
        if (session == null) {
            // Not a place TikTok knows: begin again from the newest.
            if (ours) args[4] = 0L;
            return;
        }
        while (true) {
            try {
                call.setResult(session.answer(index, () -> asked.outdated(call.thisObject)));
                return;
            } catch (HostError error) {
                session.failed(error.getCause());
                call.setThrowable(error.getCause());
                return;
            } catch (Exception | LinkageError error) {
                if (asked.outdated(call.thisObject)) {
                    call.setThrowable(new IOException("list order: outdated"));
                    return;
                }
                Session now = SESSIONS.get(call.thisObject);
                if (session.left && now != session) {
                    // The user has chosen something else in the meantime.
                    if (now == null) return;
                    session = now;
                    index = 0;
                    continue;
                }
                session.failed(error);
                SESSIONS.remove(call.thisObject);
                if (ours) call.setThrowable(new IOException("list order"));
                return;
            }
        }
    }

    private static Session numbered(long cursor) {
        WeakReference<Session> session = NUMBERED.get((int) (cursor - OURS >>> PAGE_BITS));
        return session == null ? null : session.get();
    }

    /** The user tries again what failed before anything was shown: nothing has to be read twice. */
    private static Session unfinished(Object screen, Kind kind) {
        Session session = SESSIONS.get(screen);
        return session != null && session.goesOn(kind) ? session : null;
    }

    /** From now on {@code screen} shows {@code session}; one that never got to show anything stops. */
    private static void show(Object screen, Session session) {
        Session before = session == null ? SESSIONS.remove(screen) : SESSIONS.put(screen, session);
        if (before != null && before != session) before.leave();
    }

    // ---- reposts ---------------------------------------------------------------------------

    private static boolean hookReposts() {
        Class<?> api = Hooks.findClass(UPVOTE_API, loader);
        if (api == null) return false;
        int hooked = 0;
        for (Method method : Reflect.methods(api)) {
            if (!method.getName().startsWith("getRepostVideoList") || Modifier.isStatic(method.getModifiers())
                    || !starts(method, String.class, long.class, int.class)) continue;
            Streams streams = Streams.of(method.getReturnType());
            if (streams == null) continue;
            method.setAccessible(true);
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void before(Hooks.Call call) throws Exception { reposts(call, method, streams); }
            });
            hooked++;
        }
        Class<?> tab = Hooks.findClass(REPOST_TAB, loader);
        if (tab == null) return hooked > 0;
        Hooks.hookConstructors(tab, new Hooks.Hook() {
            @Override protected void after(Hooks.Call call) { TABS.put(call.thisObject, Boolean.TRUE); }
        });
        for (Method method : Reflect.methods(tab)) {
            // page(count, offset, scene, user, …): the tab asks UpvoteApi inside of it, on the same thread.
            if (method.getParameterCount() != 5 || !starts(method, int.class, long.class, int.class, String.class)) continue;
            Hooks.tryHook(method, new Hooks.Hook() {
                @Override protected void before(Hooks.Call call) { REPOST_CALLER.set(call.thisObject); }

                @Override protected void after(Hooks.Call call) { REPOST_CALLER.remove(); }
            });
        }
        return hooked > 0;
    }

    private static void reposts(Hooks.Call call, Method request, Streams streams) throws Exception {
        if (RAW.get() != null) return;
        Object[] args = call.args;
        String owner = owner();
        if (owner == null || !owner.equals(args[0])) return;
        long offset = (Long) args[1];
        Object caller = REPOST_CALLER.get();
        Object screen = caller == null ? call.thisObject : caller;
        if (offset == 0) {
            Hooks.setExtra(screen, ASKED, new Object());
            Session before = Kind.REPOSTS.plain() ? null : unfinished(screen, Kind.REPOSTS);
            show(screen, Kind.REPOSTS.plain() ? null : before != null ? before : new Reposts(owner, call.thisObject, request, args));
        }
        Session session = SESSIONS.get(screen);
        if (session == null) return;
        // The tab counts on by the page size, whatever the pages hold.
        long index = offset / Math.max(1, (Integer) args[2]);
        Object refresh = Hooks.getExtra(screen, ASKED);
        BooleanSupplier outdated = () -> Hooks.getExtra(screen, ASKED) != refresh;
        call.setResult(streams.of(() -> {
            try {
                Object answer = session.answer(index, outdated);
                // The tab drops an answer from before its refresh, but would leave its videos out of the new list.
                if (outdated.getAsBoolean()) throw new Stopped();
                return answer;
            } catch (Exception | LinkageError error) {
                if (session.left || outdated.getAsBoolean()) throw error;
                session.failed(error instanceof HostError ? error.getCause() : error);
                if (error instanceof HostError) throw error;
                SESSIONS.remove(screen, session);
                if (index != 0) throw error;
                return session.request(0, (Integer) args[2]);
            }
        }));
    }

    /** One of the screen's texts, or of the arguments it was opened with, is the user's id. */
    private static boolean mentions(Object screen, String owner) {
        Object arguments = Reflect.call(screen, "getArguments");
        if (arguments instanceof Bundle) {
            for (String key : ((Bundle) arguments).keySet()) if (owner.equals(((Bundle) arguments).get(key))) return true;
        }
        for (Class<?> type = screen.getClass(); type != Object.class && !type.getName().startsWith("androidx."); type = type.getSuperclass()) {
            for (Field field : Reflect.fields(type)) {
                if (field.getType() != String.class || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    if (owner.equals(field.get(screen))) return true;
                } catch (IllegalAccessException next) {
                    // Another field may tell.
                }
            }
        }
        return false;
    }

    // ---- one reading of a list -------------------------------------------------------------

    /** TikTok's own failure to load a page; its screens know how to show it. */
    private static final class HostError extends Exception {
        HostError(Throwable cause) { super(cause); }
    }

    /** The list is not needed any more, or not yet. */
    private static final class Stopped extends IOException {
        Stopped() { super("stopped"); }
    }

    /** A list as one TikTok screen reads it, page by page. */
    private abstract static class Session implements OrderedList.Source {
        final Kind kind;
        final int number = NUMBER.incrementAndGet();
        private final String owner;
        private final int order;
        private final long fromMs;
        private final OrderedList list;
        private final String[] words;
        /** What is noted about the places where the pages of the list join. */
        private String marks;
        /** What was handed out, for a screen that asks again or is behind another one. */
        private final List<OrderedList.Batch> pages = new CopyOnWriteArrayList<>();
        /** TikTok's latest answer; ours are copies of it with other videos. */
        private volatile Object latest;
        private int burst;
        /** Whether the page that is being read is not needed any more, or not yet. */
        private BooleanSupplier needless;
        private volatile boolean opened;
        /** Its screen shows another list; a video opened from it may still go on with this one. */
        private volatile boolean replaced;
        /** Nobody waits for it any more. */
        volatile boolean left;

        Session(Kind kind, String owner) {
            this.kind = kind;
            this.owner = owner;
            order = kind.order();
            fromMs = kind.fromMs;
            words = words(kind);
            long now = System.currentTimeMillis();
            // Newest first, the chosen day is the last one that is shown.
            long start = fromMs == 0 || order != OrderedList.NEWEST ? fromMs : nextDay(fromMs);
            marks = notes().getString(marksKey(), "");
            list = new OrderedList(this, order, PAGE, AccountDate.createdSeconds(owner, now / 1_000) * 1_000, now,
                    marks(marks), new Random()).from(start);
            NUMBERED.values().removeIf(session -> session.get() == null);
            NUMBERED.put(number, new WeakReference<>(this));
        }

        /** TikTok's answer for one page. */
        abstract Object request(long cursor, int count) throws Exception;

        abstract OrderedList.Page read(Object answer, long cursor, int count);

        /** Puts our page in TikTok's answer; {@code next} is the cursor of the page after it. */
        abstract void fill(Object copy, OrderedList.Batch batch, long next);

        final void leave() {
            replaced = true;
            if (!opened) left = true;
        }

        /** Whether this is the list the user wants now and nothing of it was shown yet. */
        final boolean goesOn(Kind kind) {
            return !opened && !left && kind == this.kind && kind.order() == order && kind.fromMs == fromMs
                    && Arrays.equals(words(kind), words) && Objects.equals(owner(), owner);
        }

        private static String[] words(Kind kind) {
            String wanted = SettingsSearch.normalize(kind.words);
            return wanted.isEmpty() ? null : wanted.split(" ");
        }

        /** TikTok's answer with the videos of our page {@code index}, unless it turns out to be {@code needless}. */
        final Object answer(long index, BooleanSupplier needless) throws Exception {
            if (opened) return answer(index, false, needless);
            Handler main = new Handler(Looper.getMainLooper());
            Runnable notice = toast(S.LIST_WAIT);
            main.postDelayed(notice, NOTICE_MS);
            kind.loading.incrementAndGet();
            ListOrderBar.refresh();
            try {
                return answer(index, true, needless);
            } finally {
                main.removeCallbacks(notice);
                kind.loading.decrementAndGet();
                ListOrderBar.refresh();
            }
        }

        private Object answer(long index, boolean first, BooleanSupplier needless) throws Exception {
            int at = (int) Math.min(index, pages.size());
            OrderedList.Batch page = page(at, first, needless);
            Object copy = copy(latest);
            fill(copy, page, OURS + ((long) number << PAGE_BITS) + at + 1);
            if (page.more && at + 1 == pages.size()) ahead(at + 1);
            return copy;
        }

        private OrderedList.Batch page(int at, boolean first, BooleanSupplier needless) throws Exception {
            if (at < pages.size()) return pages.get(at);
            synchronized (this) {
                // Somebody else may have read it in the meantime.
                if (at < pages.size()) return pages.get(at);
                long start = SystemClock.elapsedRealtime();
                burst = 0;
                this.needless = needless;
                OrderedList.Batch page;
                try {
                    page = next(start);
                } finally {
                    // It may know the screen, and the session must not hold on to that.
                    this.needless = null;
                }
                pages.add(page);
                opened = true;
                if (first) opened(SystemClock.elapsedRealtime() - start);
                remember();
                return page;
            }
        }

        /** Reads the next page while the user looks at this one. */
        private void ahead(int at) {
            Thread thread = new Thread(Safe.run("list order", () -> {
                try {
                    page(at, false, () -> replaced || burst >= HURRY);
                } catch (Stopped later) {
                    // Goes on when TikTok asks for the page.
                } catch (Exception | LinkageError error) {
                    // TikTok will ask for it, and then show what is wrong.
                    failed(error);
                }
            }), "tpx-list-ahead");
            thread.setDaemon(true);
            thread.start();
        }

        /** Notes where the pages join, so that the next reading of the list finds its way at once. */
        private void remember() {
            StringBuilder text = new StringBuilder();
            for (long mark : list.marks()) text.append(text.length() == 0 ? "" : " ").append(mark);
            if (marks.contentEquals(text)) return;
            marks = text.toString();
            notes().edit().putString(marksKey(), marks).apply();
        }

        private static long[] marks(String text) {
            if (text.isEmpty()) return new long[0];
            String[] parts = text.split(" ");
            long[] marks = new long[parts.length];
            try {
                for (int i = 0; i < marks.length; i++) marks[i] = Long.parseLong(parts[i]);
            } catch (NumberFormatException damaged) {
                return new long[0];
            }
            return marks;
        }

        private OrderedList.Batch next(long start) throws Exception {
            while (true) {
                try {
                    return list.next();
                } catch (OrderedList.StillSearching goOn) {
                    if (SystemClock.elapsedRealtime() - start > PATIENCE_MS) throw new HostError(goOn);
                }
            }
        }

        private void opened(long took) {
            RuntimeLog.log("list order: " + this + " after " + took + " ms");
            Boolean dated = list.dated();
            if (dated != null && dated != ListOrder.dated(kind)) notes().edit().putBoolean(kind.id() + "_dated", dated).apply();
            if (Boolean.FALSE.equals(dated) && fromMs != 0 && kind.fromMs == fromMs) kind.fromMs = 0;
            if (words != null && pages.get(0).items.isEmpty()) new Handler(Looper.getMainLooper()).post(toast(S.NOTHING_FOUND));
        }

        private static Runnable toast(S text) {
            return Safe.run("list order", () -> Toast.makeText(app, I18n.get(text), Toast.LENGTH_SHORT).show());
        }

        @Override public final OrderedList.Page load(long cursor, int count) throws Exception {
            if (left || needless.getAsBoolean()) throw new Stopped();
            if (++burst > HURRY) Thread.sleep(PAUSE_MS);
            Object answer = request(cursor, count);
            if (answer == null) throw new IOException("no answer");
            latest = answer;
            return read(answer, cursor, count);
        }

        @Override public final String id(Object video) {
            Object id = Reflect.call(video, "getAid");
            return id instanceof String && !((String) id).isEmpty() ? (String) id : null;
        }

        @Override public final boolean wanted(Object video) { return words == null || matches(video, words); }

        final void failed(Throwable error) { RuntimeLog.log("list order: " + this + " failed: " + error); }

        private String marksKey() { return kind.id() + "_marks_" + owner; }

        @Override public final String toString() {
            return kind.id() + " " + order + (words == null ? "" : ", search")
                    + (fromMs == 0 ? "" : ", from a date") + ", " + list.describe();
        }
    }

    private static long nextDay(long ms) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(ms);
        day.add(Calendar.DAY_OF_MONTH, 1);
        return day.getTimeInMillis();
    }

    /** What is remembered about the lists: where they end and whether they are kept by time. */
    private static SharedPreferences notes() { return app.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    private static final class Grid extends Session {
        private final WeakReference<Object> model;
        private final Method load;
        private final Object[] args;

        Grid(Kind kind, String owner, Object model, Method load, Object[] args) {
            super(kind, owner);
            this.model = new WeakReference<>(model);
            this.load = load;
            this.args = args.clone();
        }

        @Override Object request(long cursor, int count) throws Exception {
            Object target = model.get();
            if (target == null) throw new IOException("the list is gone");
            Object[] now = args.clone();
            // As TikTok loads more: a new answer, without a lower end.
            now[0] = false;
            now[3] = -1L;
            now[4] = cursor;
            now[5] = count;
            return raw(() -> send(load, target, now));
        }

        @Override OrderedList.Page read(Object answer, long cursor, int count) {
            Object items = Reflect.call(answer, "getItems");
            Object next = Reflect.get(answer, "cursor");
            // The saved list goes on from cursor, the others and its folders from maxCursor.
            if (kind != Kind.SAVED || Long.valueOf(0).equals(next)) next = Reflect.get(answer, "maxCursor");
            return new OrderedList.Page(items instanceof List ? new ArrayList<>((List<?>) items) : null,
                    Integer.valueOf(1).equals(Reflect.get(answer, "hasMore")), next instanceof Long ? (Long) next : 0);
        }

        @Override void fill(Object copy, OrderedList.Batch batch, long next) {
            Hooks.setField(copy, "items", batch.items);
            Hooks.setField(copy, "hasMore", batch.more ? 1 : 0);
            Hooks.setField(copy, "cursor", next);
            Hooks.setField(copy, "maxCursor", next);
            Hooks.setField(copy, "minCursor", 0L);
            // An answer from the middle of the list says that there is more above it.
            if (Reflect.get(copy, "hasMoreUp") instanceof Integer) Hooks.setField(copy, "hasMoreUp", 0);
        }
    }

    private static final class Reposts extends Session {
        private final Object api;
        private final Method request;
        private final Object[] args;
        /** Who reposted a video, and the note with it. */
        private final Map<String, Object> notes = new HashMap<>();

        Reposts(String owner, Object api, Method request, Object[] args) {
            super(Kind.REPOSTS, owner);
            this.api = api;
            this.request = request;
            this.args = args.clone();
        }

        @Override Object request(long cursor, int count) throws Exception {
            Object[] now = args.clone();
            now[1] = cursor;
            now[2] = count;
            Object stream = raw(() -> send(request, api, now));
            Object answer;
            try {
                answer = RepostCleaner.await(stream);
            } catch (IOException error) {
                throw new HostError(error.getCause() == null ? error : error.getCause());
            }
            RepostCleaner.check(answer);
            return answer;
        }

        @Override OrderedList.Page read(Object answer, long cursor, int count) {
            Object items = Reflect.get(answer, "repostList");
            Object lists = Reflect.get(answer, "upvoteLists");
            if (lists instanceof List) {
                for (Object note : (List<?>) lists) {
                    Object id = Reflect.get(note, "itemId");
                    if (id instanceof String) notes.put((String) id, note);
                }
            }
            return new OrderedList.Page(items instanceof List ? (List<?>) items : null,
                    Boolean.TRUE.equals(Reflect.get(answer, "hasMore")), cursor + count);
        }

        @Override void fill(Object copy, OrderedList.Batch batch, long next) {
            List<Object> with = new ArrayList<>();
            for (Object video : batch.items) {
                Object note = notes.get(id(video));
                if (note != null) with.add(note);
            }
            Hooks.setField(copy, "repostList", batch.items);
            Hooks.setField(copy, "hasMore", batch.more);
            Hooks.setField(copy, "upvoteLists", with);
        }
    }

    /** Every word is in the caption, the author's names or the sound. */
    static boolean matches(Object video, String[] words) {
        Object author = Reflect.call(video, "getAuthor");
        Object sound = Reflect.call(video, "getMusic");
        StringBuilder text = new StringBuilder();
        for (Object part : new Object[]{Reflect.call(video, "getDesc"), Reflect.call(video, "getTitle"),
                Reflect.call(author, "getNickname"), Reflect.call(author, "getUniqueId"),
                Reflect.call(sound, "getMusicName"), Reflect.call(sound, "getAuthorName")}) {
            if (part instanceof String) text.append((String) part).append('\n');
        }
        String found = SettingsSearch.normalize(text.toString());
        for (String word : words) if (!found.contains(word)) return false;
        return true;
    }

    // ---- reflection ------------------------------------------------------------------------

    /** Calls a TikTok method; what it throws stays apart from our own errors. */
    private static Object send(Method method, Object target, Object[] args) throws HostError, IllegalAccessException {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException error) {
            throw new HostError(error.getCause());
        }
    }

    private static void invoke(Object target, String name, Object... args) {
        for (Method method : Reflect.publicMethods(target.getClass())) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try {
                method.setAccessible(true);
                method.invoke(target, args);
            } catch (ReflectiveOperationException error) {
                RuntimeLog.log("list order: reload failed: " + (error.getCause() == null ? error : error.getCause()));
            }
            return;
        }
        RuntimeLog.log("list order: " + name + " not found");
    }

    /** A shallow copy. TikTok keeps and changes the answers it gets, so none is handed out twice. */
    private static Object copy(Object source) throws ReflectiveOperationException {
        Object copy = source.getClass().getConstructor().newInstance();
        for (Class<?> type = source.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (Field field : Reflect.fields(type)) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                field.set(copy, field.get(source));
            }
        }
        return copy;
    }

    /**
     * Makes TikTok's reactive streams. Their classes are obfuscated, so the factory is known by its
     * shape: create(source), where the source has one method that takes an emitter, and the emitter
     * takes a value, an error and the end.
     */
    static final class Streams {
        private final Method create, value, end, error;

        private Streams(Method create, Method value, Method end, Method error) {
            this.create = create;
            this.value = value;
            this.end = end;
            this.error = error;
        }

        static Streams of(Class<?> stream) {
            for (Method create : Reflect.methods(stream)) {
                Class<?>[] types = create.getParameterTypes();
                if (!Modifier.isStatic(create.getModifiers()) || types.length != 1 || !types[0].isInterface()
                        || !stream.isAssignableFrom(create.getReturnType()) || types[0].isAssignableFrom(stream)) continue;
                Method[] source = types[0].getMethods();
                if (source.length != 1 || source[0].getParameterCount() != 1 || source[0].getReturnType() != void.class) continue;
                Class<?> emitter = source[0].getParameterTypes()[0];
                Method value = null, end = null, error = null, failed = null;
                if (emitter.isInterface()) for (Method method : emitter.getMethods()) {
                    Class<?>[] takes = method.getParameterTypes();
                    boolean silent = method.getReturnType() == void.class;
                    if (takes.length == 0 && silent) end = method;
                    else if (takes.length == 1 && takes[0] == Object.class && silent) value = method;
                    else if (takes.length == 1 && takes[0] == Throwable.class && silent) failed = method;
                    // tryOnError: false instead of a crash when nobody listens any more.
                    else if (takes.length == 1 && takes[0] == Throwable.class) error = method;
                }
                if (value == null || end == null || failed == null) continue;
                create.setAccessible(true);
                return new Streams(create, value, end, error == null ? failed : error);
            }
            return null;
        }

        /** A stream that runs {@code task} on a thread of its own once somebody listens. */
        Object of(Callable<Object> task) throws ReflectiveOperationException {
            Class<?> source = create.getParameterTypes()[0];
            return create.invoke(null, Proxy.newProxyInstance(source.getClassLoader(), new Class<?>[]{source}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    return "hashCode".equals(method.getName()) ? (Object) System.identityHashCode(proxy) : "list order stream";
                }
                Object emitter = args[0];
                Thread thread = new Thread(Safe.run("list order", () -> emit(emitter, task)), "tpx-list-order");
                thread.setDaemon(true);
                thread.start();
                return null;
            }));
        }

        private void emit(Object emitter, Callable<Object> task) {
            try {
                Object result;
                try {
                    result = task.call();
                } catch (Exception | LinkageError failure) {
                    error.invoke(emitter, failure instanceof HostError ? failure.getCause() : failure);
                    return;
                }
                value.invoke(emitter, result);
                end.invoke(emitter);
            } catch (ReflectiveOperationException broken) {
                Safe.log("list order", broken);
            }
        }
    }
}
