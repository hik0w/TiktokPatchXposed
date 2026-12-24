package com.golda.patchertiktok;

import android.content.Context;
import android.icu.text.MeasureFormat;
import android.icu.text.NumberFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Counts what is watched for the recap in the settings: the time the player really moves, on the
 * clock, so a faster playback counts for less. Everything stays in TikTok's own private folder on
 * the phone, one file per account; nothing is sent anywhere.
 */
final class WatchRecap {
    /** The player reports several times a second. A longer silence is a pause. */
    private static final long SILENCE_MS = 1_500L;
    /** A video that is swiped away sooner does not count. */
    private static final long GLIMPSE_MS = 1_000L;
    /** A long video is written down in pieces of this length. */
    private static final long PIECE_MS = 5_000L;
    private static final long SAVE_MS = 5_000L;

    private static final ScheduledExecutorService IO = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "tpx-recap");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile File folder;

    /** The video on the screen: when it last moved, how far it was, and the time not yet written down. */
    private static String playing;
    private static long moved, position, pending;
    private static boolean counted;
    private static Object author;

    /** Only {@link #IO} uses the log. */
    private static WatchLog log;
    private static String account;
    private static boolean unsaved;

    private WatchRecap() { }

    static void install(Context context) { folder = context.getFilesDir(); }

    /** The player has come to {@code at} in the video {@code id}. */
    static synchronized void progress(String id, long at) {
        if (id == null || id.isEmpty()) return;
        long now = SystemClock.elapsedRealtime();
        if (!id.equals(playing)) {
            writeDown();
            playing = id;
            counted = false;
            author = null;
        } else if (at == position) {
            return;
        } else if (now - moved <= SILENCE_MS) {
            pending += now - moved;
            if (author == null) author = author(id);
            if (pending >= PIECE_MS) writeDown();
        }
        moved = now;
        position = at;
    }

    private static void writeDown() {
        long ms = pending;
        pending = 0;
        if (ms < GLIMPSE_MS && !counted) return;
        boolean another = !counted;
        counted = true;
        String creator = text(author, "getUid");
        String nickname = text(author, "getNickname");
        String name = nickname == null ? text(author, "getUniqueId") : nickname;
        int day = today();
        IO.execute(Safe.run("watch recap", () -> {
            load().add(day, name == null ? null : creator, name, ms, another);
            if (unsaved) return;
            unsaved = true;
            IO.schedule(Safe.run("watch recap", WatchRecap::save), SAVE_MS, TimeUnit.MILLISECONDS);
        }));
    }

    /** Who made the video, once the feed on the screen shows the same one. */
    private static Object author(String id) {
        Object post = AutoScroll.visiblePost(AutoScroll.visiblePanel());
        return post != null && id.equals(Reflect.call(post, "getAid")) ? Reflect.call(post, "getAuthor") : null;
    }

    private static String text(Object from, String getter) {
        Object text = from == null ? null : Reflect.call(from, getter);
        return text instanceof String && !((String) text).trim().isEmpty() ? ((String) text).trim() : null;
    }

    /** Hands a copy of the signed-in account's log to {@code ready} on the main thread. */
    static void read(Consumer<WatchLog> ready) {
        synchronized (WatchRecap.class) {
            writeDown();
        }
        IO.execute(Safe.run("watch recap", () -> {
            java.io.ByteArrayOutputStream copy = new java.io.ByteArrayOutputStream();
            WatchLog result;
            try {
                load().write(new DataOutputStream(copy));
                result = WatchLog.read(new DataInputStream(new java.io.ByteArrayInputStream(copy.toByteArray())));
            } catch (java.io.IOException error) {
                result = new WatchLog();
            }
            WatchLog shown = result;
            new Handler(Looper.getMainLooper()).post(Safe.run("watch recap", () -> ready.accept(shown)));
        }));
    }

    /** Forgets everything that was counted for the signed-in account. */
    static void clear() {
        synchronized (WatchRecap.class) {
            pending = 0;
        }
        IO.execute(Safe.run("watch recap", () -> {
            load();
            log = new WatchLog();
            File file = file();
            if (file != null) file.delete();
        }));
    }

    /** The signed-in account's log; what was counted for another one is saved first. */
    private static WatchLog load() {
        String current = SeenVideos.currentAccount();
        if (log != null && current.equals(account)) return log;
        if (log != null) save();
        account = current;
        log = new WatchLog();
        File file = file();
        if (file == null || !file.isFile()) return log;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            log = WatchLog.read(in);
        } catch (java.io.IOException error) {
            RuntimeLog.log("watch recap: file not read, " + error.getClass().getSimpleName());
        }
        return log;
    }

    private static void save() {
        unsaved = false;
        File file = file();
        if (file == null || log.isEmpty()) return;
        File temp = new File(file.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
            log.write(out);
        } catch (java.io.IOException error) {
            RuntimeLog.log("watch recap: file not written, " + error.getClass().getSimpleName());
            return;
        }
        temp.renameTo(file);
    }

    private static File file() {
        File dir = folder;
        return dir == null ? null : new File(dir, "tpx_recap_" + account + ".bin");
    }

    static int today() { return (int) LocalDate.now().toEpochDay(); }

    static String time(long ms) {
        MeasureFormat format = MeasureFormat.getInstance(I18n.labelLocale(), MeasureFormat.FormatWidth.SHORT);
        long minutes = ms / 60_000;
        if (minutes == 0) return format.formatMeasures(new Measure(ms / 1_000, MeasureUnit.SECOND));
        Measure rest = new Measure(minutes % 60, MeasureUnit.MINUTE);
        return minutes < 60 ? format.formatMeasures(rest)
                : format.formatMeasures(new Measure(minutes / 60, MeasureUnit.HOUR), rest);
    }

    /** How far a thumb has moved the feed: each video is one screen further. */
    static String distance(DisplayMetrics screen, int videos) {
        double metres = videos * (double) screen.heightPixels / screen.ydpi * 0.0254;
        boolean far = metres >= 1_000;
        Locale locale = I18n.labelLocale();
        NumberFormat numbers = NumberFormat.getInstance(locale);
        numbers.setMaximumFractionDigits(far || metres < 10 ? 1 : 0);
        return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, numbers)
                .format(far ? new Measure(metres / 1_000, MeasureUnit.KILOMETER) : new Measure(metres, MeasureUnit.METER));
    }
}
