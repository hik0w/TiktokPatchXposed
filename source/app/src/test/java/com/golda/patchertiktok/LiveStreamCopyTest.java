package com.golda.patchertiktok;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static com.golda.patchertiktok.LiveStreamCopy.End.*;
import static com.golda.patchertiktok.LiveStreamCopy.MIN_BYTES;
import static org.junit.Assert.*;

public class LiveStreamCopyTest {
    private static byte[] flv(int length) {
        byte[] bytes = new byte[length];
        byte[] header = {'F', 'L', 'V', 1, 5, 0, 0, 0, 9};
        System.arraycopy(header, 0, bytes, 0, Math.min(bytes.length, header.length));
        for (int i = 13; i < length; i++) bytes[i] = (byte) i;
        return bytes;
    }

    private static InputStream source(byte[] data, int first, boolean failRead, boolean failClose) {
        return new FilterInputStream(new ByteArrayInputStream(data)) {
            private int count;
            @Override public int read(byte[] b, int off, int len) throws IOException {
                int got = super.read(b, off, count++ < 10 ? Math.min(first, len) : len);
                if (got < 0 && failRead) throw new IOException("lost connection");
                return got;
            }
            @Override public void close() throws IOException {
                super.close();
                if (failClose) throw new IOException("disconnect on close");
            }
        };
    }

    private static LiveStreamCopy.End send(InputStream in, OutputStream out) throws IOException {
        return new LiveStreamCopy().transfer(() -> in, out, () -> false, () -> 1L, () -> false);
    }

    @Test public void fragmentedHeaderAndEofAreLossless() throws IOException {
        byte[] expected = flv(MIN_BYTES + 37);
        for (int first = 1; first <= 9; first++) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(EOF, send(source(expected, first, false, false), out));
            assertArrayEquals(expected, out.toByteArray());
        }
    }

    @Test public void connectionLossKeepsAllCompletedWritesIncludingAtThreshold() throws IOException {
        for (int length : new int[]{MIN_BYTES, MIN_BYTES + 17, 3 * MIN_BYTES + 51}) {
            byte[] expected = flv(length);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(NETWORK, send(source(expected, 2, true, true), out));
            assertArrayEquals(expected, out.toByteArray());
        }
    }

    @Test public void sourceCloseFailureCanStillSave() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(NETWORK, send(source(flv(MIN_BYTES), 1, false, true), out));
        assertEquals(MIN_BYTES, out.size());
    }

    @Test public void shortStreamIsNeverPublished() {
        for (int length : new int[]{0, 1, 8, 9, MIN_BYTES - 1}) {
            for (boolean broken : new boolean[]{true, false}) {
                assertThrows(IOException.class, () -> send(source(flv(length), 1, broken, true), new ByteArrayOutputStream()));
            }
        }
    }

    @Test public void invalidFlvOrIncompleteHeaderIsNotANetworkRecovery() {
        for (int index : new int[]{0, 1, 2, 5, 8}) {
            byte[] bad = flv(MIN_BYTES * 2);
            bad[index] = (byte) (index == 5 ? 2 : 0);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertThrows(IOException.class, () -> send(source(bad, 1, true, true), out));
            assertEquals(0, out.size());
        }
        byte[] bad = flv(MIN_BYTES);
        bad[6] = 2;
        assertThrows(IOException.class, () -> send(source(bad, 1, true, false), new ByteArrayOutputStream()));
    }

    @Test public void destinationErrorsAlwaysWinEvenIfNetworkAlsoFails() {
        for (String step : new String[]{"write", "flush", "close"}) {
            OutputStream out = new OutputStream() {
                int written;
                @Override public void write(int one) throws IOException {
                    if (++written > MIN_BYTES && step.equals("write")) throw new IOException("write");
                }
                @Override public void flush() throws IOException {
                    if (step.equals("flush")) throw new IOException("flush");
                }
                @Override public void close() throws IOException {
                    if (step.equals("close")) throw new IOException("close");
                }
            };
            IOException e = assertThrows(IOException.class, () -> send(source(flv(MIN_BYTES + 10), 3, true, true), out));
            assertEquals(step, e.getMessage());
        }
    }

    @Test public void destinationClosesWhenNetworkCannotOpen() {
        AtomicBoolean closed = new AtomicBoolean();
        OutputStream out = new ByteArrayOutputStream() { @Override public void close() { closed.set(true); } };
        assertThrows(IOException.class, () -> new LiveStreamCopy().transfer(() -> { throw new IOException("open"); },
                out, () -> false, () -> 0, () -> false));
        assertTrue(closed.get());
    }

    @Test public void manualStopAndElapsedTimeStopKeepThePrefix() throws IOException {
        for (boolean timed : new boolean[]{false, true}) {
            LiveStreamCopy copy = new LiveStreamCopy();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(timed ? TIME : STOP, copy.transfer(
                    () -> new ByteArrayInputStream(flv(MIN_BYTES * 2)), out,
                    () -> !timed && copy.bytes() != 0, () -> copy.bytes() == 0 ? 0 : LiveStreamCopy.MAX_MS, () -> false));
            assertEquals(MIN_BYTES, copy.bytes());
            assertEquals(MIN_BYTES, out.size());
        }
        assertEquals(6L * 3600000, LiveStreamCopy.MAX_MS);
    }

    @Test public void disconnectDuringManualStopStillSaves() throws IOException {
        AtomicBoolean stopped = new AtomicBoolean();
        InputStream input = new FilterInputStream(new ByteArrayInputStream(flv(MIN_BYTES))) {
            @Override public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                if (n >= 0) return n;
                stopped.set(true);
                throw new IOException("stop");
            }
        };
        assertEquals(STOP, new LiveStreamCopy().transfer(() -> input, new ByteArrayOutputStream(),
                stopped::get, () -> 0, () -> false));
    }

    @Test public void exactSizeLimitCannotOvershootByABuffer() throws IOException {
        assertEquals(4L * 1024 * 1024 * 1024, LiveStreamCopy.MAX_BYTES);
        LiveStreamCopy copy = new LiveStreamCopy(MIN_BYTES + 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(SIZE, copy.transfer(() -> new ByteArrayInputStream(flv(MIN_BYTES * 2)), out,
                () -> false, () -> 0, () -> false));
        assertEquals(MIN_BYTES + 1, out.size());
        assertEquals(out.size(), copy.bytes());
    }

    @Test public void spaceIsCheckedOncePerSixteenMiB() throws IOException {
        LiveStreamCopy copy = new LiveStreamCopy();
        AtomicInteger checks = new AtomicInteger();
        OutputStream sink = new OutputStream() {
            @Override public void write(int value) { }
            @Override public void write(byte[] b, int off, int len) { }
        };
        InputStream repeated = new InputStream() {
            final byte[] block = flv(MIN_BYTES);
            @Override public int read() { return -1; }
            @Override public int read(byte[] b, int off, int len) {
                if (copy.bytes() >= 40L << 20) return -1;
                System.arraycopy(block, 0, b, off, len);
                return len;
            }
        };
        assertEquals(SPACE, copy.transfer(() -> repeated, sink, () -> false,
                () -> 0, () -> checks.incrementAndGet() == 2));
        assertEquals(32L << 20, copy.bytes());
        assertEquals(2, checks.get());
    }
}
