package com.golda.patchertiktok;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Bounded, on-demand reads of Android exit traces. Never search arbitrary memory dumps for words. */
final class ExitTrace {
    private static final int ANR_BYTES = 6 * 1024;
    private static final int START_BYTES = 32 * 1024;
    private static final int TEXT_BYTES = 128 * 1024;
    private static final int LOW_RAM_BYTES = 4 * 1024 * 1024;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final String JIT_NOTE =
            "Pattern: ART JIT / DexCache::SetResolvedType (compare JingMatrix/Vector#1091; cause unconfirmed)\n";

    private ExitTrace() { }

    static String read(InputStream input, boolean anr, boolean lowRam) throws IOException {
        int limit = anr ? ANR_BYTES : lowRam ? LOW_RAM_BYTES : MAX_BYTES;
        byte[] data = new byte[Math.min(START_BYTES, limit)];
        int read = 0;
        while (read < limit) {
            if (read == data.length) {
                if (read == START_BYTES && Tombstone.isText(data, read)) limit = TEXT_BYTES;
                // Check EOF before doubling. Exact-sized inputs need no extra allocation.
                int next = input.read();
                if (next < 0) break;
                data = Arrays.copyOf(data, Math.min(limit, read * 2));
                data[read++] = (byte) next;
            }
            int n = input.read(data, read, data.length - read);
            if (n <= 0) break;
            read += n;
        }
        if (read == 0) return null;
        if (anr) return new String(data, 0, read, StandardCharsets.UTF_8);
        String parsed = Tombstone.read(data, read);
        if (parsed == null) return "(unrecognised native crash record; raw data omitted)";
        return artJitPattern(parsed) ? parsed + JIT_NOTE : parsed;
    }

    /** Require the fault, the crashed thread and frame zero together. Not a diagnosis. */
    static boolean artJitPattern(String trace) {
        boolean segv = false, jit = false, top = false;
        for (String line : trace.split("\n")) {
            String s = line.trim();
            if (s.startsWith("signal ") && s.contains("SIGSEGV")) segv = true;
            if (s.startsWith("crashed thread: Jit thread pool (")
                    || s.startsWith("pid:") && s.contains("name: Jit thread pool ")) jit = true;
            if (s.startsWith("#00 pc ") && s.contains("libart.so ")
                    && s.contains("DexCache::SetResolvedType(")) top = true;
        }
        return segv && jit && top;
    }
}
