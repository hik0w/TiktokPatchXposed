package com.golda.patchertiktok;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class WatchLogTest {
    private final WatchLog log = new WatchLog();

    @Test public void addsUpDaysAndEverything() {
        assertTrue(log.isEmpty());
        log.add(100, "a", "Ann", 5_000, true);
        log.add(100, "a", "Ann", 2_000, false);
        log.add(101, "b", "Bob", 1_000, true);
        log.add(106, null, null, 4_000, true);

        assertEquals(100, log.since());
        assertSum(1, 7_000, log.day(100));
        assertSum(0, 0, log.day(103));
        assertSum(2, 5_000, log.sum(101, 107));
        assertSum(3, 12_000, log.total());
    }

    @Test public void namesTheCreatorsWatchedLongest() {
        log.add(1, "a", "Ann", 3_000, true);
        log.add(1, "b", "Bob", 9_000, true);
        log.add(2, "c", "Cleo", 1_000, true);
        log.add(2, "a", "Annie", 8_000, true);
        log.add(2, null, null, 50_000, true);

        assertEquals(Arrays.asList("Annie 11000", "Bob 9000"), names(log.top(2)));
        assertEquals(3, log.top(10).size());
    }

    @Test public void staysSmall() {
        for (int day = 0; day < 3 * WatchLog.DAYS; day++) log.add(day, "u" + day, "n", 1_000 + day, true);

        int last = 3 * WatchLog.DAYS - 1;
        assertSum(WatchLog.DAYS, log.sum(0, last).ms, log.sum(last - WatchLog.DAYS + 1, last));
        assertSum(0, 0, log.sum(0, last - WatchLog.DAYS));
        // What was forgotten still counts in the total.
        assertEquals(3 * WatchLog.DAYS, log.total().videos);
        assertEquals(0, log.since());
        assertTrue(log.top(Integer.MAX_VALUE).size() <= 2 * WatchLog.CREATORS);
        assertEquals("u" + last, log.top(1).get(0).id);
    }

    @Test public void comesBackAsItWasWritten() throws IOException {
        log.add(20_446, "a", "Ann 🎄", 5_000, true);
        log.add(20_447, "b", "بوب", 7_000, true);
        WatchLog copy = read(written());

        assertEquals(20_446, copy.since());
        assertSum(2, 12_000, copy.total());
        assertSum(1, 7_000, copy.day(20_447));
        assertEquals(Arrays.asList("بوب 7000", "Ann 🎄 5000"), names(copy.top(5)));
        // The copy goes its own way.
        copy.add(20_448, "a", "Ann", 1_000, true);
        assertSum(2, 12_000, log.total());
    }

    @Test public void refusesABrokenFile() throws IOException {
        log.add(1, "a", "Ann", 5_000, true);
        byte[] whole = written();

        assertThrows(IOException.class, () -> read(Arrays.copyOf(whole, whole.length - 3)));
        assertThrows(IOException.class, () -> read(new byte[64]));
    }

    private byte[] written() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        log.write(new DataOutputStream(out));
        return out.toByteArray();
    }

    private static WatchLog read(byte[] file) throws IOException {
        return WatchLog.read(new DataInputStream(new ByteArrayInputStream(file)));
    }

    private static List<String> names(List<WatchLog.Creator> creators) {
        return creators.stream().map(creator -> creator.name + " " + creator.ms).collect(Collectors.toList());
    }

    private static void assertSum(int videos, long ms, WatchLog.Sum sum) {
        assertEquals(videos, sum.videos);
        assertEquals(ms, sum.ms);
    }
}
