package com.golda.patchertiktok;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.golda.patchertiktok.CommentRecord.text;
import static com.golda.patchertiktok.CommentRecord.validId;

/** Each list owns its cursor and seen IDs. A failed reply list does not discard the root page. */
final class CommentPages {
    interface Source {
        JSONObject page(String parent, long cursor) throws Exception;
        default void cancel() { }
    }

    interface Batch {
        void accept(List<JSONObject> items) throws IOException, JSONException;
    }

    private final CommentExport job;
    private final Source source;
    private final AtomicInteger failures = new AtomicInteger();
    long resume;

    CommentPages(CommentExport job, Source source) {
        this.job = job;
        this.source = source;
    }

    boolean valid(JSONObject item, String parent) {
        String id = text(item, "cid");
        if (!validId(id) || id.equals(parent)) return false;
        String post = text(item, "aweme_id");
        if (!post.isEmpty() && !"0".equals(post) && !job.videoId.equals(post)) return false;
        String thread = text(item, "reply_id");
        return !validId(thread) || thread.equals(parent);
    }

    String read(String parent, Batch output) throws IOException, JSONException {
        Set<String> seen = new HashSet<>();
        long cursor = 0;
        int emptyPages = 0;
        String problem = null;
        while (!job.stopped) {
            // Avoid one timeout per remaining thread when the connection drops.
            if (parent != null && failures.get() >= 3) return "repeated request failures";
            JSONObject page;
            try {
                page = source.page(parent, cursor);
            } catch (Exception error) {
                failures.incrementAndGet();
                return job.stopped ? "stopped" : "request failed (" + error.getClass().getSimpleName() + ")";
            }
            if (job.stopped) return "stopped";
            job.lastResponse = System.nanoTime();
            if (page == null || page.optInt("status_code", -1) != 0) {
                failures.incrementAndGet();
                return "request refused";
            }
            failures.set(0);
            if (parent == null) job.reportTotal(cursor, page.optLong("total"));
            JSONArray items = page.optJSONArray("comments");
            String more = text(page, "has_more");
            boolean last = "0".equals(more) || "false".equalsIgnoreCase(more);
            if (items == null) {
                if (last && page.optLong("total", -1) == 0 && page.isNull("comments")) return problem;
                return "missing comments";
            }
            if (last && items.length() == 0 && seen.isEmpty() && page.optLong("total") > 0) return "missing comments";
            List<JSONObject> batch = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (!valid(item, parent)) problem = "invalid comment";
                else if (seen.add(text(item, "cid"))) batch.add(item);
            }
            if (!batch.isEmpty()) output.accept(batch);
            if (job.stopped) return "stopped";
            if (last) return problem;
            if (!CommentRecord.flag(page, "has_more")) return "invalid pagination";
            long next = page.optLong("cursor", -1);
            if (next <= cursor) return "cursor stalled";
            emptyPages = batch.isEmpty() ? emptyPages + 1 : 0;
            if (emptyPages >= 3) return "no new comments";
            cursor = next;
            if (parent == null) resume = cursor;
        }
        return "stopped";
    }
}
