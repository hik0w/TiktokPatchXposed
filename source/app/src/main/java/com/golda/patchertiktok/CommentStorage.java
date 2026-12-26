package com.golda.patchertiktok;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;

import org.json.JSONException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Download/comments_<video id>/comments.json and relative attachment paths. */
final class CommentStorage implements CommentFiles.Store {
    private final ContentResolver resolver;
    private final CommentExport job;
    private final MediaDownload.Target folder;
    private final List<Uri> created = new ArrayList<>();
    private boolean failed;

    CommentStorage(ContentResolver resolver, CommentExport job) throws IOException {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("Downloads requires Android 10");
        this.resolver = resolver;
        this.job = job;
        folder = new MediaDownload.Target(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                Environment.DIRECTORY_DOWNLOADS + "/comments_" + job.videoId);
    }

    String write(CommentPages.Source source, boolean attachments) throws IOException, JSONException {
        Uri row = MediaDownload.pending(resolver, folder, "comments.json", "application/json");
        if (row == null) throw new IOException("MediaStore insert failed");
        boolean published = false;
        try {
            OutputStream stream = resolver.openOutputStream(row, "w");
            if (stream == null) throw new IOException("MediaStore stream unavailable");
            try (Writer out = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                job.write(out, source, attachments ? this : null);
            }
            MediaDownload.publish(resolver, row);
            published = true;
            return folder.path;
        } finally {
            if (!published) {
                MediaDownload.delete(resolver, row);
                rollback();
            }
        }
    }

    @Override public String save(CommentAttachment file, String url) throws IOException {
        MediaDownload.Target target = new MediaDownload.Target(folder.collection, folder.path + "/" + file.folder);
        Uri row = MediaDownload.transfer(resolver, target, file.kind, url, true, () -> job.stopped,
                extension -> file.name + "." + extension);
        boolean keep = false;
        try {
            String name = displayName(row);
            synchronized (created) {
                if (failed) throw new IOException("Export ended");
                created.add(row);
                keep = true;
            }
            return name;
        } finally {
            if (!keep) MediaDownload.delete(resolver, row);
        }
    }

    // MediaStore assigns a different name when a previous export already contains this file.
    private String displayName(Uri row) throws IOException {
        try (Cursor cursor = resolver.query(row, new String[]{MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty() && !name.contains("/") && !name.startsWith(".")) return name;
            }
        }
        throw new IOException("Missing media name");
    }

    private void rollback() {
        synchronized (created) { failed = true; }
        for (Uri row : created) MediaDownload.delete(resolver, row);
    }
}
