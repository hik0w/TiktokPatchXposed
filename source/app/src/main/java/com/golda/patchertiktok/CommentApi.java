package com.golda.patchertiktok;

import org.json.JSONObject;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Both lists use TikTok's own read-only client and share one request clock per export. */
final class CommentApi implements CommentPages.Source {
    private static final long MIN_INTERVAL = 400;
    private final CommentExport job;
    private final Object api;
    private final Method get;
    private final Method execute;
    private final Method cancel;
    private final Method status;
    private final Field body;
    private final List<Object> active = new ArrayList<>(2);
    private long next = System.nanoTime();
    private long interval = MIN_INTERVAL;
    private boolean largePages = true;
    private boolean blocked;

    CommentApi(ClassLoader loader, CommentExport job) throws ReflectiveOperationException {
        this(job, Class.forName("com.ss.android.ugc.aweme.comment.commentlist.api.CommentApi", true, loader),
                Class.forName("com.ss.android.ugc.aweme.net.CommonApi", false, loader));
    }

    CommentApi(CommentExport job, Class<?> owner, Class<?> common) throws ReflectiveOperationException {
        this.job = job;
        Field client = field(owner, null);
        api = client.getType().getMethod("create", Class.class).invoke(client.get(null), common);
        get = common.getMethod("doGet", String.class, Map.class);
        Class<?> call = get.getReturnType();
        execute = call.getMethod("execute");
        cancel = call.getMethod("cancel");
        Class<?> response = execute.getReturnType();
        body = field(response, Object.class);
        status = statusMethod(response);
    }

    // The client is the only static interface field. The response has a single erased body field.
    private static Field field(Class<?> owner, Class<?> type) throws NoSuchFieldException {
        Field found = null;
        for (Field field : Reflect.fields(owner)) {
            if (Modifier.isStatic(field.getModifiers()) != (type == null)) continue;
            if (type == null ? !field.getType().isInterface() : field.getType() != type) continue;
            if (found != null) throw new NoSuchFieldException("ambiguous comment client");
            found = field;
        }
        if (found == null) throw new NoSuchFieldException("comment client unavailable");
        found.setAccessible(true);
        return found;
    }

    private static Method statusMethod(Class<?> response) throws NoSuchMethodException {
        Method found = null;
        for (Method method : Reflect.methods(response)) {
            if (Modifier.isStatic(method.getModifiers()) || method.getParameterCount() != 0
                    || method.getReturnType() != int.class) continue;
            if (found != null) throw new NoSuchMethodException("ambiguous HTTP status");
            found = method;
        }
        if (found == null) throw new NoSuchMethodException("missing HTTP status");
        found.setAccessible(true);
        return found;
    }

    @Override public JSONObject page(String parent, long cursor) throws Exception {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("cursor", Long.toString(cursor));
        query.put("channel_id", "0");
        query.put("need_translation", "false");
        if (CommentRecord.validId(job.authorId)) query.put("author_id", job.authorId);
        String path;
        if (parent == null) {
            path = "/aweme/v2/comment/list/";
            query.put("aweme_id", job.videoId);
            query.put("aweme_type", Integer.toString(job.videoType));
            query.put("forward_page_type", "1");
        } else {
            path = "/aweme/v1/comment/list/reply/";
            query.put("item_id", job.videoId);
            query.put("comment_id", parent);
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean large = parent == null && largePages;
            query.put("count", large ? "50" : "20");
            Object call = get.invoke(api, path, query);
            begin(call);
            try {
                Object response;
                try {
                    response = execute.invoke(call);
                } catch (InvocationTargetException error) {
                    if (!(error.getCause() instanceof IOException) || job.stopped) throw error;
                    slowDown(0, false);
                    continue;
                }
                int http = (int) status.invoke(response);
                JSONObject page = null;
                if (http == 200) {
                    Object value = body.get(response);
                    if (value instanceof String) page = new JSONObject((String) value);
                }
                int code = page == null ? http : page.optInt("status_code", -1);
                if (code == 0) {
                    success();
                    return page;
                }
                if (code == 429 || code == 408 || code >= 500 && code < 600) {
                    slowDown(retryAfter(response), code == 429 && attempt > 0);
                    continue;
                }
                if (large && (code == 400 || code == 422 || page != null && code != 401 && code != 403)) {
                    largePages = false;
                    continue;
                }
                if (page != null) return page;
                throw new IOException("Comment request refused");
            } finally {
                synchronized (this) { active.remove(call); }
            }
        }
        throw new IOException("Comment request failed");
    }

    private synchronized void begin(Object call) throws InterruptedException, IOException {
        while (!job.stopped && !blocked) {
            long delay = next - System.nanoTime();
            if (delay <= 0) {
                // Space starts, not completed responses. Do not hold the lock during network I/O.
                next = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(interval);
                active.add(call);
                return;
            }
            TimeUnit.NANOSECONDS.timedWait(this, delay);
        }
        if (job.stopped) throw new InterruptedException();
        throw new IOException("Comment requests paused");
    }

    private synchronized void success() {
        interval = Math.max(MIN_INTERVAL, interval - 100);
    }

    private synchronized void slowDown(long seconds, boolean limitedAgain) {
        if (limitedAgain || seconds > 60) {
            blocked = true;
            notifyAll();
            return;
        }
        interval = Math.min(3200, interval * 2);
        long pause = Math.max(2 * interval, seconds * 1000);
        next = Math.max(next, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(pause));
        job.retryAt = next;
    }

    // The raw response nests a list of HTTP headers. Their readable "Name: value" survives obfuscation.
    private static long retryAfter(Object response) {
        try {
            for (Field raw : Reflect.fields(response.getClass())) {
                if (Modifier.isStatic(raw.getModifiers()) || raw.getType().isPrimitive()) continue;
                for (Field field : Reflect.fields(raw.getType())) {
                    if (field.getType() != List.class || Modifier.isStatic(field.getModifiers())) continue;
                    Object headers = field.get(raw.get(response));
                    if (!(headers instanceof List)) continue;
                    for (Object header : (List<?>) headers) {
                        String line = String.valueOf(header);
                        if (!line.regionMatches(true, 0, "Retry-After:", 0, 12)) continue;
                        String value = line.substring(12).trim();
                        try {
                            return Long.parseLong(value);
                        } catch (NumberFormatException ignored) {
                            long until = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond();
                            return until - System.currentTimeMillis() / 1000;
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        return 0;
    }

    @Override public void cancel() {
        List<Object> running;
        synchronized (this) {
            blocked = true;
            notifyAll();
            running = new ArrayList<>(active);
        }
        for (Object call : running) {
            try { cancel.invoke(call); } catch (ReflectiveOperationException ignored) { }
        }
    }
}
