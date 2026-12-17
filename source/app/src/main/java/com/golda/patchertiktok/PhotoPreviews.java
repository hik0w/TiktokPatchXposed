package com.golda.patchertiktok;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** One grid, no persistent files or full images. Only request visible thumbnails. */
final class PhotoPreviews implements PhotoPicker.Loader {
    private static final int MAX_BYTES = 768 * 1024;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor workers;
    private final LruCache<Integer, Bitmap> cache;
    private final int limit;
    private volatile boolean closed;

    PhotoPreviews(boolean lowMemory) {
        int count = lowMemory ? 1 : 2;
        limit = lowMemory ? 144 : 224;
        cache = new LruCache<Integer, Bitmap>((lowMemory ? 1 : 4) * 1024 * 1024) {
            @Override protected int sizeOf(Integer position, Bitmap image) { return image.getAllocationByteCount(); }
        };
        workers = new ThreadPoolExecutor(count, count, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32),
                task -> {
                    Thread thread = new Thread(task, "photo-previews");
                    thread.setDaemon(true);
                    thread.setPriority(Thread.NORM_PRIORITY - 1);
                    return thread;
                });
        workers.allowCoreThreadTimeOut(true);
    }

    @Override public Runnable load(int position, List<String> urls, Consumer<Bitmap> display) {
        if (closed) return null;
        Bitmap cached = cache.get(position);
        if (cached != null) {
            display.accept(cached);
            return null;
        }
        try {
            Future<?> job = workers.submit(() -> {
                Bitmap result = fetch(urls);
                if (closed || Thread.currentThread().isInterrupted()) return;
                main.post(Safe.run("photo thumbnail", () -> {
                    if (closed) return;
                    if (result != null) cache.put(position, result);
                    display.accept(result);
                }));
            });
            return () -> {
                job.cancel(true);
                if (job instanceof Runnable) workers.remove((Runnable) job);
            };
        } catch (RejectedExecutionException full) {
            display.accept(null);
            return null;
        }
    }

    private Bitmap fetch(List<String> urls) {
        for (int i = 0; i < Math.min(urls.size(), 2); i++) {
            if (closed || Thread.currentThread().isInterrupted()) return null;
            HttpURLConnection connection = null;
            try {
                connection = MediaDownload.openThumbnail(urls.get(i));
                long length = connection.getContentLengthLong();
                if (length > MAX_BYTES || closed) continue;
                try (InputStream stream = connection.getInputStream()) {
                    byte[] data = PreviewImage.read(stream, length, MAX_BYTES);
                    if (data == null || closed || Thread.currentThread().isInterrupted()) continue;
                    Bitmap bitmap = decode(data, limit);
                    if (bitmap != null) return bitmap;
                }
            } catch (IOException | RuntimeException ignored) {
                // A failed preview must never trigger a request for the original.
            } finally {
                if (connection != null) {
                    try { connection.disconnect(); } catch (RuntimeException ignored) { }
                }
            }
        }
        return null;
    }

    static Bitmap decode(byte[] data, int limit) throws IOException {
        if (data == null || data.length > MAX_BYTES || limit <= 0 || limit > 256) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth < 1 || options.outHeight < 1 || Math.max(options.outWidth, options.outHeight) > 8192)
            return null;
        options.inSampleSize = PreviewImage.sample(options.outWidth, options.outHeight, limit);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    @Override public void close() {
        closed = true;
        workers.shutdownNow();
        main.removeCallbacksAndMessages(null);
        cache.evictAll();
    }
}
