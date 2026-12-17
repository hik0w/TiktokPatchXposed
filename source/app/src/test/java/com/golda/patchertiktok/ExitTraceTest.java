package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class ExitTraceTest {
    private static final String JIT = "*** *** ***\n"
            + "pid: 321, tid: 654, name: Jit thread pool  >>> example.app <<<\n"
            + "signal 11 (SIGSEGV), code 2\n"
            + "#00 pc 000ab000  /apex/com.android.art/lib64/libart.so (art::mirror::DexCache::SetResolvedType(int)+408)\n";

    private String read(String data) throws IOException {
        return ExitTrace.read(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)), false, false);
    }

    @Test public void noRawWordExtractionFromAnUnknownFormat() throws IOException {
        String trace = read("\u0000some.private.so message\u0000Java_private_contents\u0000SIGstuff");
        assertNotNull(trace);
        assertFalse(trace, trace.contains("private"));
        assertFalse(trace, trace.contains("SIGstuff"));
        assertTrue(trace, trace.contains("omitted"));
        assertNull(read(""));
    }

    @Test public void onlyTheSpecificArtCrashGetsAPatternNote() throws IOException {
        String result = read(JIT + "--- --- ---\n#00 pc ffff  private.so");
        assertTrue(result, result.contains("Vector#1091"));
        assertTrue(result, result.contains("cause unconfirmed"));
        assertFalse(result, result.contains("private"));
        for (String other : new String[]{JIT.replace("Jit thread pool", "main"), JIT.replace("SIGSEGV", "SIGABRT"),
                JIT.replace("#00", "#01"), JIT.replace("libart.so", "libc.so"), JIT.replace("SetResolvedType", "Copy")}) {
            assertFalse(read(other).contains("Vector#1091"));
        }
    }

    @Test public void shortReadsPreserveTheWholeCrashAndDoNotRequestMegabytes() throws IOException {
        byte[] data = JIT.getBytes(StandardCharsets.UTF_8);
        ByteArrayInputStream input = new ByteArrayInputStream(data) {
            @Override public int read(byte[] b, int off, int len) {
                assertTrue(b.length <= 32 * 1024);
                return super.read(b, off, Math.min(7, len));
            }
        };
        assertTrue(ExitTrace.read(input, false, false).contains("Vector#1091"));
    }

    @Test public void aFrameAfterTheFirstChunkIsStillRecognised() throws IOException {
        String text = JIT.replace("#00", "x".repeat(40 * 1024) + "\n#00");
        assertTrue(read(text).contains("Vector#1091"));
    }

    @Test public void lowMemoryAndFreezeLimitsAreEnforcedWhileReading() throws IOException {
        for (boolean anr : new boolean[]{true, false}) {
            final int limit = anr ? 6 * 1024 : 4 * 1024 * 1024;
            InputStream input = new InputStream() {
                int remaining = limit;
                @Override public int read() {
                    assertTrue(remaining-- > 0);
                    return 0;
                }
                @Override public int read(byte[] b, int off, int len) {
                    assertTrue(len <= remaining);
                    remaining -= len;
                    return len;
                }
                @Override public int available() { return remaining; }
            };
            assertNotNull(ExitTrace.read(input, anr, true));
            assertEquals(0, input.available());
        }
    }
}
