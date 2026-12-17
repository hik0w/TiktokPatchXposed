package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

public class SettingsMigrationTest {
    private static JSONObject backup() throws Exception {
        return new JSONObject().put("module", "TiktokPatchXposed").put("version", 1);
    }

    @Test public void exportHasIndependentSwitchesAndOneValidatedGesture() throws Exception {
        JSONObject exported = new JSONObject(Prefs.export());
        assertFalse(exported.has(Prefs.EXTRA_FEATURES));
        assertFalse(exported.has(Prefs.NO_DOUBLE_TAP_LIKE));
        assertEquals(8, new HashSet<>(Arrays.asList(Prefs.EXTRA_GROUPS)).size());
        for (String key : Prefs.EXTRA_GROUPS) {
            assertEquals(key, Prefs.on(key), exported.getBoolean(key));
            assertTrue(key, Arrays.asList(Prefs.RESTART_KEYS).contains(key));
        }
        assertFalse(Arrays.asList(Prefs.RESTART_KEYS).contains(Prefs.DOUBLE_TAP_ACTION));
        assertFalse(Arrays.asList(Prefs.RESTART_KEYS).contains(Prefs.EXTRA_FEATURES));
        assertEquals(Prefs.doubleTapAction(), exported.getString(Prefs.DOUBLE_TAP_ACTION));
        assertTrue(Prefs.reviewBackup(exported.toString()).changes.isEmpty());
    }

    @Test public void oldSwitchesExpandBeforeComparingForBothStates() throws Exception {
        for (boolean legacy : new boolean[]{true, false}) {
            JSONObject current = backup().put(Prefs.DOUBLE_TAP_ACTION, "comments");
            for (String key : Prefs.EXTRA_GROUPS) current.put(key, !legacy);
            JSONObject old = backup().put(Prefs.EXTRA_FEATURES, legacy).put(Prefs.NO_DOUBLE_TAP_LIKE, legacy);
            old.remove("version");
            SettingsBackup delta = SettingsBackup.parse(old.toString(), current);
            assertEquals(9, delta.changes.size());
            for (String key : Prefs.EXTRA_GROUPS) assertEquals(key, legacy, delta.changes.get(key));
            assertEquals(legacy ? "none" : "like", delta.changes.get(Prefs.DOUBLE_TAP_ACTION));
            for (String key : delta.changes.keySet()) current.put(key, delta.changes.get(key));
            assertTrue(SettingsBackup.parse(old.toString(), current).changes.isEmpty());
        }
    }

    @Test public void newerChoicesWinRegardlessOfTheOrderInTheFile() throws Exception {
        JSONObject current = backup().put(Prefs.DOUBLE_TAP_ACTION, "like");
        for (String key : Prefs.EXTRA_GROUPS) current.put(key, true);
        for (boolean legacyFirst : new boolean[]{true, false}) {
            JSONObject input = backup();
            if (legacyFirst) input.put(Prefs.EXTRA_FEATURES, false).put(Prefs.NO_DOUBLE_TAP_LIKE, true);
            input.put(Prefs.EXTRA_CHAT_ARCHIVE, true).put(Prefs.DOUBLE_TAP_ACTION, "comments");
            if (!legacyFirst) input.put(Prefs.EXTRA_FEATURES, false).put(Prefs.NO_DOUBLE_TAP_LIKE, true);
            SettingsBackup delta = SettingsBackup.parse(input.toString(), current);
            assertEquals(8, delta.changes.size());
            assertFalse(delta.changes.containsKey(Prefs.EXTRA_CHAT_ARCHIVE));
            assertEquals("comments", delta.changes.get(Prefs.DOUBLE_TAP_ACTION));
        }
    }

    @Test public void partialBackupDoesNotReapplyAnyOfTheOtherDefaults() throws Exception {
        JSONObject incoming = backup().put(Prefs.EXTRA_GESTURES, false);
        JSONObject current = backup().put(Prefs.EXTRA_GESTURES, true).put(Prefs.EXTRA_CHAT_ARCHIVE, false)
                .put(Prefs.DOUBLE_TAP_ACTION, "comments");
        SettingsBackup delta = SettingsBackup.parse(incoming.toString(), current);
        assertEquals(1, delta.changes.size());
        assertEquals(false, delta.changes.get(Prefs.EXTRA_GESTURES));
    }

    @Test public void invalidNewAndLegacyValuesRejectTheWholeBackup() throws Exception {
        assertNull(Prefs.reviewBackup(backup().put(Prefs.EXTRA_GESTURES, false) + "\0trailing"));
        for (Object bad : new Object[]{"", "LIKE", "none ", "unknown", true, 1, JSONObject.NULL, new JSONObject()}) {
            JSONObject input = backup().put(Prefs.EXTRA_GESTURES, false).put(Prefs.DOUBLE_TAP_ACTION, bad);
            assertNull(input.toString(), Prefs.reviewBackup(input.toString()));
        }
        for (String name : new String[]{Prefs.NO_DOUBLE_TAP_LIKE, Prefs.EXTRA_FEATURES, Prefs.EXTRA_FEED_DATE}) {
            for (Object bad : new Object[]{"false", 1, JSONObject.NULL, new JSONObject()}) {
                JSONObject input = backup().put(Prefs.DOUBLE_TAP_ACTION, "comments").put(name, bad);
                assertNull(input.toString(), Prefs.reviewBackup(input.toString()));
            }
        }
    }

    @Test public void explicitFalseWinsOverAnEnabledLegacyBundle() throws Exception {
        JSONObject before = backup();
        for (String key : Prefs.EXTRA_GROUPS) before.put(key, true);
        for (String key : Prefs.EXTRA_GROUPS) {
            JSONObject incoming = backup().put(key, false).put(Prefs.EXTRA_FEATURES, true);
            SettingsBackup delta = SettingsBackup.parse(incoming.toString(), before);
            assertEquals(key, 1, delta.changes.size());
            assertEquals(key, false, delta.changes.get(key));
        }
    }
}
