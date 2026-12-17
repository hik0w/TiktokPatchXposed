package com.golda.patchertiktok;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** One FLV transfer. Only an interrupted source can produce a usable partial recording. */
final class LiveStreamCopy {
    static final int MIN_BYTES = 64 * 1024;
    static final long MAX_BYTES = 4L << 30;
    static final long MAX_MS = 6 * 3_600_000L;
    static final int SPACE_INTERVAL = 16 << 20;
    private static final int HEADER = 9;

    interface Source { InputStream open() throws IOException; }
    enum End { EOF, STOP, NETWORK, SIZE, TIME, SPACE }

    private final long limit;
    private long bytes;

    LiveStreamCopy() { this(MAX_BYTES); }

    LiveStreamCopy(long limit) {
        if (limit < MIN_BYTES || limit > MAX_BYTES) throw new IllegalArgumentException("Invalid file limit");
        this.limit = limit;
    }

    long bytes() { return bytes; }

    /** Takes ownership of the destination even when opening the network stream fails. */
    End transfer(Source source, OutputStream destination, BooleanSupplier stop,
                 LongSupplier elapsed, BooleanSupplier lowSpace) throws IOException {
        try (OutputStream out = destination) {
            if (out == null) throw new IOException("MediaStore stream unavailable");
            End end = null;
            try (InputStream in = source.open()) {
                if (in == null) throw new IOException("LIVE stream unavailable");
                end = copy(in, out, stop, elapsed, lowSpace);
            } catch (IOException error) {
                // end is assigned only after a validated copy. A failure at this point can
                // only be input.close(). Output writes, flushes and close always propagate.
                if (end == null) throw error;
                if (end == End.EOF) end = stop.getAsBoolean() ? End.STOP : End.NETWORK;
            }
            return end;
        }
    }

    private End copy(InputStream in, OutputStream out, BooleanSupplier stop,
                     LongSupplier elapsed, BooleanSupplier lowSpace) throws IOException {
        byte[] buffer = new byte[MIN_BYTES];
        int buffered = 0;
        long minimum = MIN_BYTES;
        long nextSpaceCheck = SPACE_INTERVAL;
        End reason;
        for (;;) {
            if (stop.getAsBoolean()) { reason = End.STOP; break; }
            if (bytes >= limit) { reason = End.SIZE; break; }
            if (elapsed.getAsLong() >= MAX_MS) { reason = End.TIME; break; }
            int capacity = (int) Math.min(buffer.length, limit - bytes);
            int read;
            try {
                read = in.read(buffer, buffered, capacity - buffered);
                if (read == 0) throw new IOException("Empty LIVE read");
            } catch (IOException error) {
                if (bytes < minimum) throw error;
                reason = stop.getAsBoolean() ? End.STOP : End.NETWORK;
                break;
            }
            if (read < 0) { reason = End.EOF; break; }
            buffered += read;
            if (bytes == 0) {
                if (buffered < HEADER) continue;
                long offset = ((buffer[5] & 255L) << 24) | ((buffer[6] & 255) << 16)
                        | ((buffer[7] & 255) << 8) | (buffer[8] & 255);
                if (buffer[0] != 'F' || buffer[1] != 'L' || buffer[2] != 'V'
                        || offset < HEADER || offset > (1 << 20)) throw new IOException("Invalid FLV header");
                minimum = Math.max(minimum, offset + 4);
            }
            out.write(buffer, 0, buffered);
            bytes += buffered;
            buffered = 0;
            if (bytes >= nextSpaceCheck) {
                if (lowSpace.getAsBoolean()) { reason = End.SPACE; break; }
                nextSpaceCheck += SPACE_INTERVAL;
            }
        }
        if (bytes < minimum) throw new IOException("Stream ended at once");
        out.flush();
        return reason;
    }
}
