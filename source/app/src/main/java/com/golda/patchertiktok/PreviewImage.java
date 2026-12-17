package com.golda.patchertiktok;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Resource bounds for the settings screen's small sticker and avatar previews. */
final class PreviewImage {
    private PreviewImage() { }

    /** Largest power of two that keeps the long edge at or above the requested size. */
    static int sample(int width, int height, int limit) throws IOException {
        if (width <= 0 || height <= 0 || limit <= 0) throw new IOException("Invalid preview dimensions");
        return Integer.highestOneBit(Math.max(1, Math.max(width, height) / limit));
    }

    /** Enforce the limit on the stream, including when a server omits or understates its length. */
    static byte[] read(InputStream input, long length, int maxBytes) throws IOException {
        if (maxBytes <= 0 || length > maxBytes || Thread.currentThread().isInterrupted()) return null;
        ByteArrayOutputStream output = new ByteArrayOutputStream(length > 0
                ? (int) Math.min(length, 128 * 1024) : Math.min(maxBytes, 8192));
        byte[] buffer = new byte[Math.min(maxBytes, 16 * 1024)];
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (read == 0 || Thread.currentThread().isInterrupted() || read > maxBytes - output.size()) return null;
            output.write(buffer, 0, read);
        }
        return output.size() == 0 ? null : output.toByteArray();
    }
}
