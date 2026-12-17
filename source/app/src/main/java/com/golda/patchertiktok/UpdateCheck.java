package com.golda.patchertiktok;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Checks GitHub for a newer release of TiktokPatchXposed. Runs automatically at most once per day
 * when the user enables it (off by default), or on demand from Settings -> More.
 */
final class UpdateCheck {
    static final String API_URL = "https://api.github.com/repos/hik0w/TiktokPatchXposed/releases/latest";
    static final String RELEASES_URL = "https://github.com/hik0w/TiktokPatchXposed/releases/latest";
    private static final long CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;
    private static final int TIMEOUT_MS = 8_000;
    private static final int MAX_BYTES = 256 * 1024;
    private static final Checks CHECKS = new Checks();
    private static final String TAG_URL = "https://github.com/hik0w/TiktokPatchXposed/releases/tag/";
    private static final Pattern TAG = Pattern.compile("(?:(\\d+)-)?[vV]?(\\d+(?:\\.\\d+){1,3})");
    private static final Pattern VERSION = Pattern.compile("[vV]?(\\d+(?:\\.\\d+){0,3})"
            + "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z.-]+)?");

    static final class Result {
        final boolean newer;
        final int versionCode;
        final String versionName;
        final String url;

        Result(boolean newer, int versionCode, String versionName, String url) {
            this.newer = newer;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.url = url;
        }
    }

    interface Callback {
        /** Called on the main thread when a manual check completes; {@code result} is null on network error. */
        void onDone(Result result);
    }

    private UpdateCheck() { }

    /** Automatic and manual callers can share a request, including its failure. */
    static final class Checks {
        private CompletableFuture<Result> running;

        synchronized CompletableFuture<Result> start(Executor executor, Supplier<Result> work) {
            if (running == null || running.isDone()) running = CompletableFuture.supplyAsync(work, executor);
            return running;
        }
    }

    static boolean due(long last, long now) {
        return last <= 0 || last > now || now - last >= CHECK_INTERVAL_MS;
    }

    static void maybeCheck(Context context) {
        if (Prefs.on(Prefs.UPDATE_CHECK) && due(Prefs.number(Prefs.UPDATE_LAST_CHECK), System.currentTimeMillis())) {
            checkAsync(null);
        }
    }

    static void checkAsync(Callback callback) {
        CompletableFuture<Result> request;
        try {
            request = CHECKS.start(task -> {
                Thread worker = new Thread(task, "tpx-update");
                worker.setDaemon(true);
                worker.start();
            }, () -> {
                String body = fetch(API_URL);
                Result result = parseRelease(body, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME);
                Prefs.cacheUpdate(System.currentTimeMillis(), result);
                return result;
            });
        } catch (RuntimeException error) {
            Safe.log("update worker", error);
            deliver(callback, null);
            return;
        }
        request.whenComplete((result, error) -> {
            if (error != null) Safe.log("update check", error);
            deliver(callback, result);
        });
    }

    private static void deliver(Callback callback, Result result) {
        if (callback == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper())
                .post(Safe.run("update check ui", () -> callback.onDone(result)));
    }

    static String availableVersion() {
        String latest = Prefs.text(Prefs.UPDATE_AVAILABLE).trim();
        if (latest.isEmpty() || latest.length() > 96 || !VERSION.matcher(latest).matches()) return "";
        long code = Prefs.number(Prefs.UPDATE_CODE);
        return newer(code, latest, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) ? latest : "";
    }

    static String availableUrl() {
        String url = Prefs.text(Prefs.UPDATE_URL).trim();
        return url.length() <= TAG_URL.length() + 96 && url.startsWith(TAG_URL)
                && TAG.matcher(url.substring(TAG_URL.length())).matches() ? url : RELEASES_URL;
    }

    private static boolean newer(long code, String name, int currentCode, String currentName) {
        return code > 0 ? code > currentCode : compareSemver(name, currentName) > 0;
    }

    /** Only a stable, top-level GitHub release tag identifies the download page for this project. */
    static Result parseRelease(String json, int currentCode, String currentName) {
        if (json == null || json.isEmpty() || json.length() > MAX_BYTES) return null;
        try {
            JSONObject release = new JSONObject(json);
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
            String tag = release.optString("tag_name", "").trim();
            if (tag.length() > 96) return null;
            Matcher parts = TAG.matcher(tag);
            if (!parts.matches()) return null;
            int code = parts.group(1) == null ? 0 : Integer.parseInt(parts.group(1));
            String name = parts.group(2);
            return new Result(newer(code, name, currentCode, currentName), code, name, TAG_URL + tag);
        } catch (JSONException | NumberFormatException badRelease) {
            return null;
        }
    }

    /** Numeric components are compared as digit strings so even a malformed long tag cannot overflow. */
    static int compareSemver(String a, String b) {
        Matcher left = VERSION.matcher(a == null ? "" : a);
        Matcher right = VERSION.matcher(b == null ? "" : b);
        boolean valid = left.matches(), otherValid = right.matches();
        if (!valid || !otherValid) return Boolean.compare(valid, otherValid);
        String[] x = left.group(1).split("\\."), y = right.group(1).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int diff = compareDigits(i < x.length ? x[i] : "0", i < y.length ? y[i] : "0");
            if (diff != 0) return diff;
        }
        String pre = left.group(2), other = right.group(2);
        if (pre == null || other == null) return Boolean.compare(pre == null, other == null);
        x = pre.split("\\.");
        y = other.split("\\.");
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            boolean numeric = digits(x[i]), otherNumeric = digits(y[i]);
            if (numeric != otherNumeric) return numeric ? -1 : 1;
            int diff = numeric ? compareDigits(x[i], y[i]) : x[i].compareTo(y[i]);
            if (diff != 0) return diff;
        }
        return Integer.compare(x.length, y.length);
    }

    private static boolean digits(String value) {
        for (int i = 0; i < value.length(); i++) if (!Character.isDigit(value.charAt(i))) return false;
        return true;
    }

    private static int compareDigits(String left, String right) {
        int a = 0, b = 0;
        while (a < left.length() - 1 && left.charAt(a) == '0') a++;
        while (b < right.length() - 1 && right.charAt(b) == '0') b++;
        int length = Integer.compare(left.length() - a, right.length() - b);
        return length != 0 ? length : left.substring(a).compareTo(right.substring(b));
    }

    private static String fetch(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "TiktokPatchXposed/" + BuildConfig.VERSION_NAME);
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_BYTES) return null;
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Throwable error) {
            RuntimeLog.log("update check failed: " + error.getClass().getSimpleName());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
