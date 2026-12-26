package com.golda.patchertiktok;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.TimeZone;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Background-only streaming into scoped storage; failed attempts remove their pending rows. */
final class MediaDownload {
    static final int PLACE_BY_TYPE = 0;
    static final int PLACE_DOWNLOAD = 1;
    static final int PLACE_DCIM = 2;

    static final class Target {
        final Uri collection;
        final String path;

        Target(Uri collection, String path) {
            this.collection = collection;
            this.path = path;
        }
    }

    private MediaDownload() { }

    static boolean save(Context context, DownloadModels.Item item, DownloadName.Info info, String batch, int index,
            int count, long now) {
        if (Build.VERSION.SDK_INT < 29) return false;
        for (String url : item.urls) {
            try {
                transfer(context.getContentResolver(), target(item.kind, info, now), item.kind, url, false, () -> false,
                        extension -> DownloadName.file(Prefs.text(Prefs.DOWNLOAD_NAME), info, item.kind, quality(item),
                                index, count, batch, extension, now, TimeZone.getDefault()));
                return true;
            } catch (Exception ignored) { }
        }
        return false;
    }

    static Uri transfer(ContentResolver resolver, Target target, DownloadFormat.Kind kind, String url,
            boolean secure, BooleanSupplier stopped, Function<String, String> name) throws IOException {
        HttpURLConnection connection = open(url, secure, stopped);
        Uri row = null;
        boolean published = false;
        try {
            if (stopped.getAsBoolean()) throw new IOException("Download stopped");
            long length = connection.getContentLengthLong();
            long limit = kind == DownloadFormat.Kind.PHOTO ? 64L << 20 : 2L << 30;
            if (length > limit) throw new IOException("Media too large");
            try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream(), 64 * 1024)) {
                input.mark(64);
                byte[] head = new byte[64];
                int count = 0;
                while (count < head.length) {
                    if (stopped.getAsBoolean()) throw new IOException("Download stopped");
                    int read = input.read(head, count, head.length - count);
                    if (read < 0) break;
                    count += read;
                }
                input.reset();
                DownloadFormat.Format format = DownloadFormat.detect(kind, head, count);
                if (format == null) throw new IOException("Unknown media container");
                row = pending(resolver, target, name.apply(format.extension), format.mime);
                if (row == null) throw new IOException("MediaStore insert failed");
                try (OutputStream output = resolver.openOutputStream(row, "w")) {
                    if (output == null) throw new IOException("MediaStore stream unavailable");
                    copy(input, output, length, limit, stopped);
                }
            }
            publish(resolver, row);
            published = true;
            return row;
        } finally {
            if (row != null && !published) delete(resolver, row);
            try { connection.disconnect(); } catch (RuntimeException ignored) { }
        }
    }

    static HttpURLConnection openThumbnail(String address) throws IOException {
        return open(address, true, () -> false);
    }

    private static HttpURLConnection open(String address, boolean secure, BooleanSupplier stopped) throws IOException {
        String current = address;
        for (int hop = 0; hop <= 5; hop++) {
            if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new IOException("Download stopped");
            if (!DownloadFormat.webUrl(current) || secure && !current.regionMatches(true, 0, "https://", 0, 8))
                throw new IOException("Unsupported URL");
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            boolean accepted = false;
            try {
                connection.setInstanceFollowRedirects(false);
                if (secure) connection.setUseCaches(false);
                connection.setConnectTimeout(secure ? 3200 : 12_000);
                connection.setReadTimeout(secure ? 4000 : 20_000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK) {
                    accepted = true;
                    return connection;
                }
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                    throw new IOException("HTTP " + status);
                String location = connection.getHeaderField("Location");
                if (location == null) throw new IOException("Redirect without location");
                current = new URL(new URL(current), location).toExternalForm();
            } finally {
                if (!accepted) connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static void copy(InputStream input, OutputStream output, long expected, long limit,
            BooleanSupplier stopped) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        long deadline = SystemClock.elapsedRealtime() + 10 * 60_000;
        for (int read; (read = input.read(buffer)) >= 0;) {
            if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted() || SystemClock.elapsedRealtime() > deadline)
                throw new IOException("Download interrupted");
            total += read;
            if (total > limit) throw new IOException("Media too large");
            output.write(buffer, 0, read);
        }
        if (total == 0 || (expected >= 0 && total != expected)) throw new IOException("Incomplete media");
    }

    private static String quality(DownloadModels.Item item) {
        if (item.width <= 0 && item.height <= 0 || item.kind == DownloadFormat.Kind.AUDIO) return "";
        if (item.kind == DownloadFormat.Kind.PHOTO) return item.width > 0 && item.height > 0 ? item.width + "x" + item.height : "";
        return DownloadFormat.resolution(item.width, item.height);
    }

    static Target target(DownloadFormat.Kind kind, DownloadName.Info info, long now) {
        long place = Prefs.number(Prefs.DOWNLOAD_PLACE);
        String folder = DownloadName.folder(Prefs.text(Prefs.DOWNLOAD_FOLDER), info, now, TimeZone.getDefault());
        if (place == PLACE_DOWNLOAD && Build.VERSION.SDK_INT >= 29) {
            return new Target(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    Environment.DIRECTORY_DOWNLOADS + "/" + folder);
        }
        String base = place == PLACE_DCIM && kind != DownloadFormat.Kind.AUDIO ? Environment.DIRECTORY_DCIM : directory(kind);
        return new Target(collection(kind), base + "/" + folder);
    }

    static Uri pending(ContentResolver resolver, Target target, String name, String mime) {
        if (Build.VERSION.SDK_INT < 29) return null;
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, target.path);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        return resolver.insert(target.collection, values);
    }

    static void publish(ContentResolver resolver, Uri row) throws IOException {
        ContentValues publish = new ContentValues();
        publish.put(MediaStore.MediaColumns.IS_PENDING, 0);
        if (resolver.update(row, publish, null, null) != 1) throw new IOException("MediaStore publish failed");
    }

    static void delete(ContentResolver resolver, Uri row) {
        try { resolver.delete(row, null, null); } catch (RuntimeException ignored) { }
    }

    static String directory(DownloadFormat.Kind kind) {
        if (kind == DownloadFormat.Kind.PHOTO) return Environment.DIRECTORY_PICTURES;
        if (kind == DownloadFormat.Kind.AUDIO) return Environment.DIRECTORY_MUSIC;
        return Environment.DIRECTORY_MOVIES;
    }

    private static Uri collection(DownloadFormat.Kind kind) {
        // Settings can still render the path example on Android 8.1 and 9.
        if (Build.VERSION.SDK_INT < 29) {
            if (kind == DownloadFormat.Kind.PHOTO) return MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            if (kind == DownloadFormat.Kind.AUDIO) return MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            return MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        }
        if (kind == DownloadFormat.Kind.PHOTO) return MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        if (kind == DownloadFormat.Kind.AUDIO) return MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }
}
