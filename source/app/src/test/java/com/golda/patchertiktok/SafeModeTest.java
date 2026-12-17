package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class SafeModeTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static String text(File record) throws java.io.IOException {
        return new String(Files.readAllBytes(record.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void threeUnexpectedClosuresStillTriggerOneRecoveryLaunch() throws Exception {
        File record = temp.newFile();
        for (int i = 0; i < 3; i++) {
            SafeMode.enter(record, 1_000_000 + i);
            assertFalse(SafeMode.active());
        }
        SafeMode.enter(record, 1_000_003);
        assertTrue(SafeMode.active());
        SafeMode.enter(record, 1_000_004);
        assertFalse(SafeMode.active());
    }

    @Test public void intentionalRestartsNeverCountAsCrashes() throws Exception {
        File record = temp.newFile();
        for (int i = 0; i < 8; i++) {
            SafeMode.enter(record, System.currentTimeMillis());
            assertFalse(SafeMode.active());
            SafeMode.plannedRestart();
            assertTrue(text(record).startsWith("0 "));
        }
    }

    @Test public void ignoreClockRollbackExpiredCountersAndMalformedRecords() throws Exception {
        File record = temp.newFile();
        for (String saved : new String[]{"3 1000001", "3 400000", "-1 999999", "99 999999",
                "3 -9223372036854775808", "3", "3 never", "3 999999 " + "x".repeat(90)}) {
            Files.write(record.toPath(), saved.getBytes(StandardCharsets.UTF_8));
            SafeMode.enter(record, 1_000_000);
            assertFalse(saved, SafeMode.active());
            assertEquals("1 1000000", text(record));
        }
    }

    @Test public void aRecordJustInsideTheWindowStillWorks() throws Exception {
        File record = temp.newFile();
        Files.write(record.toPath(), "3 400001".getBytes(StandardCharsets.UTF_8));
        SafeMode.enter(record, 1_000_000);
        assertTrue(SafeMode.active());
        SafeMode.enter(record, 1_000_001);
        assertFalse(SafeMode.active());
    }
}
