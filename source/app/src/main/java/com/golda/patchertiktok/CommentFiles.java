package com.golda.patchertiktok;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Bound the queue even for image-heavy threads. Only the export thread mutates a record's JSON. */
final class CommentFiles implements AutoCloseable {
    interface Store {
        String save(CommentAttachment file, String url) throws IOException;
    }

    private final CommentExport job;
    private final Store store;
    private final ExecutorService workers;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();

    CommentFiles(CommentExport job, Store store) {
        this.job = job;
        this.store = store;
        workers = store == null ? null : Executors.newFixedThreadPool(3);
    }

    boolean enabled() { return store != null; }

    void submit(CommentRecord item) throws IOException, JSONException {
        for (CommentAttachment file : item.files) {
            job.files++;
            if (job.stopped) continue;
            if (pending.size() >= 9) pending.remove().attach();
            pending.add(new Pending(item.json, file));
        }
    }

    private JSONObject download(CommentAttachment file) throws JSONException {
        for (CommentAttachment.Variant variant : file.variants) {
            if (job.stopped || Thread.currentThread().isInterrupted()) break;
            if (!variant.url.regionMatches(true, 0, "https://", 0, 8) || !DownloadFormat.webUrl(variant.url)) continue;
            try {
                String name = store.save(file, variant.url);
                JSONObject result = new JSONObject().put("file", file.folder + "/" + name);
                if (variant.width > 0) result.put("width", variant.width);
                if (variant.height > 0) result.put("height", variant.height);
                job.saved.incrementAndGet();
                return result;
            } catch (IOException | RuntimeException ignored) { }
        }
        return null;
    }

    private final class Pending {
        final JSONObject entry;
        final CommentAttachment file;
        final Future<JSONObject> result;

        Pending(JSONObject entry, CommentAttachment file) {
            this.entry = entry;
            this.file = file;
            result = workers.submit(() -> download(file));
        }

        void attach() throws IOException, JSONException {
            JSONObject saved = CommentExport.await(result);
            if (saved == null) return;
            if (file.kind == DownloadFormat.Kind.AUDIO) {
                entry.put("audio_file", saved.getString("file"));
                return;
            }
            JSONArray list = entry.optJSONArray(file.folder);
            if (list == null) {
                list = new JSONArray();
                entry.put(file.folder, list);
            }
            list.put(saved);
        }
    }

    void finish() throws IOException, JSONException {
        if (!pending.isEmpty()) job.phase = CommentExport.Phase.MEDIA;
        while (!pending.isEmpty()) pending.remove().attach();
    }

    @Override public void close() {
        if (workers != null) workers.shutdownNow();
    }
}
