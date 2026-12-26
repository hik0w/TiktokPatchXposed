package com.golda.patchertiktok;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** One export. Fetch independent reply lists concurrently, then write each root page in server order. */
final class CommentExport {
    enum Phase { COMMENTS, REPLIES, MEDIA, SAVING }

    private static final int REPLY_WORKERS = 2;

    final String videoId;
    final String authorId;
    final int videoType;
    private final JSONObject metadata;
    private final long postCount;
    private volatile CommentPages.Source active;
    volatile Phase phase = Phase.COMMENTS;
    volatile long expectedTotal;
    volatile long lastResponse = System.nanoTime();
    volatile long retryAt;
    volatile int roots;
    final AtomicInteger replies = new AtomicInteger();
    volatile int files;
    final AtomicInteger saved = new AtomicInteger();
    volatile boolean stopped;
    private int incomplete;
    private int written;
    boolean partial;

    CommentExport(Object post, DownloadName.Info info, boolean photo) throws JSONException {
        if (!CommentRecord.validId(info.id)) throw new IllegalArgumentException("Invalid post ID");
        videoId = info.id;
        Object stats = Reflect.call(post, "getStatistics");
        Object owner = Reflect.call(stats, "getAid");
        Object count = Reflect.call(stats, "getCommentCount");
        boolean samePost = owner == null || "".equals(owner) || videoId.equals(owner);
        postCount = samePost && count instanceof Number ? ((Number) count).longValue() : 0;
        Object type = Reflect.call(post, "getAwemeType");
        videoType = type instanceof Integer ? (int) type : 0;
        Object user = Reflect.call(post, "getAuthor");
        authorId = DownloadsPlus.text(Reflect.call(user, "getUid"));
        String url = CommentRecord.SITE + (info.author.isEmpty() ? "" : "@" + info.author + "/")
                + (photo ? "photo/" : "video/") + videoId;
        String title = DownloadsPlus.text(Reflect.call(post, "getDesc"));
        metadata = new JSONObject().put("video_url", url).put("video_id", videoId)
                .put("video_title", title == null ? JSONObject.NULL : title)
                .put("video_author", user == null ? JSONObject.NULL
                        : CommentRecord.author(authorId, info.author, info.nickname));
    }

    void reportTotal(long cursor, long reported) {
        if (reported <= 0 || reported != postCount) expectedTotal = 0;
        else if (cursor == 0) expectedTotal = reported;
    }

    int total() { return roots + replies.get(); }

    void stop() {
        if (stopped || phase == Phase.SAVING) return;
        stopped = true;
        CommentPages.Source source = active;
        if (source != null) source.cancel();
    }

    void write(Writer output, CommentPages.Source source, CommentFiles.Store store) throws IOException, JSONException {
        CommentPages pages = new CommentPages(this, source);
        ExecutorService workers = Executors.newFixedThreadPool(REPLY_WORKERS);
        active = source;
        String reason;
        boolean complete = false;
        try (CommentFiles media = new CommentFiles(this, store)) {
            output.write("{\n  \"comments\": [");
            reason = pages.read(null, batch -> writePage(batch, pages, workers, media, output));
            complete = true;
        } finally {
            active = null;
            workers.shutdownNow();
            if (!complete) source.cancel();
        }
        phase = Phase.SAVING;
        if (reason != null && roots == 0) throw new IOException(reason);
        if (reason == null && incomplete > 0) reason = "replies incomplete for " + incomplete + " comment(s)";
        int missing = files - saved.get();
        if (missing > 0) {
            metadata.put("missing_attachments", missing);
            if (reason == null) reason = "attachments incomplete";
        }
        partial = reason != null;
        metadata.put("downloaded_at", CommentRecord.UTC.format(Instant.now()))
                .put("total_comments", total()).put("top_level_comments", roots)
                .put("downloaded_replies", replies.get()).put("downloaded_items_total", total())
                .put("resume_cursor", pages.resume).put("partial_reason", reason);
        // Final counters are unknown when the first page is written.
        output.write("\n  ],");
        output.write(metadata.toString(2).substring(1));
    }

    private void writePage(List<JSONObject> batch, CommentPages pages, ExecutorService workers,
            CommentFiles media, Writer output) throws IOException, JSONException {
        Iterator<JSONObject> input = batch.iterator();
        ArrayDeque<Discussion> threads = new ArrayDeque<>();
        int requested = 0;
        while (input.hasNext() || !threads.isEmpty()) {
            phase = Phase.REPLIES;
            // Keep at most one running and one queued reply list per worker.
            while (input.hasNext() && requested < 2 * REPLY_WORKERS) {
                Discussion thread = new Discussion(input.next(), pages, media.enabled());
                threads.add(thread);
                if (thread.root.json.optLong("reply_count") > 0) {
                    thread.pending = workers.submit(() -> thread.load(pages));
                    requested++;
                }
                media.submit(thread.root);
            }
            int ready = 0;
            for (Discussion thread : threads) {
                thread.join(media);
                ready++;
                if (thread.pending != null) requested--;
                // Let the workers continue with the next lists while we write completed ones.
                if (input.hasNext() && requested == REPLY_WORKERS) break;
            }
            media.finish();
            for (int i = 0; i < ready; i++) threads.remove().write(output);
        }
        phase = Phase.COMMENTS;
        lastResponse = System.nanoTime();
    }

    private final class Discussion {
        final CommentRecord root;
        final boolean media;
        final Map<String, CommentRecord> items = new LinkedHashMap<>();
        Future<String> pending;

        Discussion(JSONObject raw, CommentPages pages, boolean media) throws JSONException {
            this.media = media;
            root = new CommentRecord(raw, null, media);
            roots++;
            JSONArray preview = raw.optJSONArray("reply_comment");
            if (preview == null) return;
            for (int i = 0; i < preview.length(); i++) {
                JSONObject reply = preview.optJSONObject(i);
                if (pages.valid(reply, root.id)) put(reply);
            }
        }

        private void put(JSONObject raw) throws JSONException {
            CommentRecord record = new CommentRecord(raw, root.id, media);
            if (items.put(record.id, record) == null) replies.incrementAndGet();
        }

        String load(CommentPages pages) throws IOException, JSONException {
            return pages.read(root.id, batch -> {
                for (JSONObject raw : batch) put(raw);
            });
        }

        void join(CommentFiles files) throws IOException, JSONException {
            if (pending != null) {
                String error = await(pending);
                if (error == null && items.size() < root.json.optLong("reply_count")) error = "fewer replies than reported";
                if (error != null) {
                    root.json.put("_replies_error", error);
                    incomplete++;
                }
            }
            for (CommentRecord reply : items.values()) {
                String id = reply.json.optString("replied_to_id");
                CommentRecord target = root.id.equals(id) ? root : items.get(id);
                if (target != null) {
                    String username = target.json.getJSONObject("author").getString("username");
                    if (!username.isEmpty()) reply.json.put("replied_to_username", username);
                }
                files.submit(reply);
            }
        }

        void write(Writer output) throws IOException, JSONException {
            if (written++ != 0) output.write(',');
            output.write("\n    ");
            // Append replies individually so a long thread never needs a second full copy as a string.
            String head = root.json.toString(2);
            output.write(head.substring(0, head.length() - 1).trim().replace("\n", "\n    "));
            output.write(",\n      \"replies\": [");
            boolean first = true;
            for (CommentRecord reply : items.values()) {
                if (!first) output.write(',');
                first = false;
                output.write("\n        ");
                output.write(reply.json.toString(2).replace("\n", "\n        "));
            }
            if (!first) output.write("\n      ");
            output.write("]\n    }");
        }
    }

    static <T> T await(Future<T> work) throws IOException {
        try {
            return work.get();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException(error);
        } catch (ExecutionException error) {
            throw new IOException(error.getCause());
        }
    }
}
