package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;

public class SettingsBackupUndoTest {
    private static JSONObject snapshot() throws Exception {
        return new JSONObject().put("module", "TiktokPatchXposed").put("version", 1);
    }

    @Test public void onlyImportedFieldsThatAreStillCurrentAreReverted() throws Exception {
        JSONObject before = snapshot().put(Prefs.HIDE_PHOTOS, false).put(Prefs.FILTER_WORDS, "before")
                .put(Prefs.LIVE, true);
        JSONObject after = snapshot().put(Prefs.HIDE_PHOTOS, true).put(Prefs.FILTER_WORDS, "from backup");
        SettingsBackup plan = SettingsBackup.parse(after.toString(), before);
        assertTrue(plan.stillCurrent(before));
        assertTrue(plan.stillCurrent(before.put(Prefs.LIVE, false)));
        assertFalse(plan.stillCurrent(before.put(Prefs.FILTER_WORDS, "a later edit")));
        before.put(Prefs.HIDE_PHOTOS, true);
        SettingsBackup undo = plan.undo(before);
        assertEquals(Collections.singletonMap(Prefs.HIDE_PHOTOS, false), undo.changes);
        assertTrue(undo.stillCurrent(before));
        before.put(Prefs.HIDE_PHOTOS, false);
        assertFalse(undo.stillCurrent(before));
        assertTrue(plan.undo(before).changes.isEmpty());
    }

    @Test public void typedValuesSurviveJsonNumbersChangingWidth() throws Exception {
        JSONObject before = snapshot().put(Prefs.OLD_VIDEO_HOURS, 24L).put(Prefs.OLD_VIDEO_DAYS, 90)
                .put(Prefs.FILTER_MIN_LIKES, 1).put(Prefs.FILTER_MIN_VIEWS, 5_000_000_000L).put(Prefs.HOLD_SPEED, 0);
        JSONObject after = snapshot().put(Prefs.OLD_VIDEO_HOURS, 6).put(Prefs.OLD_VIDEO_DAYS, 5L)
                .put(Prefs.FILTER_MIN_LIKES, 500L).put(Prefs.FILTER_MIN_VIEWS, 20).put(Prefs.HOLD_SPEED, 150);
        SettingsBackup plan = SettingsBackup.parse(after.toString(), before);
        assertTrue(plan.stillCurrent(new JSONObject(before.toString())));
        SettingsBackup undo = plan.undo(new JSONObject(after.toString()));
        assertEquals(5, undo.changes.size());
        assertEquals(24, undo.changes.get(Prefs.OLD_VIDEO_HOURS));
        assertEquals(90, undo.changes.get(Prefs.OLD_VIDEO_DAYS));
        assertEquals(1L, undo.changes.get(Prefs.FILTER_MIN_LIKES));
        assertEquals(5_000_000_000L, undo.changes.get(Prefs.FILTER_MIN_VIEWS));
        assertEquals(0L, undo.changes.get(Prefs.HOLD_SPEED));
    }

    @Test public void pinsAndLabOverridesAreIndependentAndOrderDoesNotMatter() throws Exception {
        JSONObject before = snapshot().put(Prefs.AB_PINS, new JSONArray().put("old"))
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("prior", "I:1"));
        JSONObject after = snapshot().put(Prefs.AB_PINS, new JSONArray().put("one").put("two"))
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("a", "Z:true").put("b", "I:2"));
        SettingsBackup plan = SettingsBackup.parse(after.toString(), before);
        JSONObject same = snapshot().put(Prefs.AB_PINS, new JSONArray().put("two").put("one"))
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("b", "I:2").put("a", "Z:true"));
        SettingsBackup undo = plan.undo(same);
        assertEquals(2, undo.changes.size());
        assertEquals(Collections.singleton("old"), undo.changes.get(Prefs.AB_PINS));
        assertEquals("I:1", ((JSONObject) undo.changes.get(SettingsBackup.OVERRIDES)).getString("prior"));
        same.getJSONObject(SettingsBackup.OVERRIDES).put("c", "S:new");
        assertFalse(undo.stillCurrent(same));
        assertEquals(Collections.singleton(Prefs.AB_PINS), plan.undo(same).changes.keySet());
        same.getJSONArray(Prefs.AB_PINS).put("manual");
        assertTrue(plan.undo(same).changes.isEmpty());
    }

    @Test public void restoringFirstEditsClearsOnlyThoseCollections() throws Exception {
        JSONObject before = snapshot().put(Prefs.AB_PINS, new JSONArray());
        JSONObject after = snapshot().put(Prefs.AB_PINS, new JSONArray().put("pin"))
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("flag", "Z:false"));
        SettingsBackup plan = SettingsBackup.parse(after.toString(), before);
        assertTrue(plan.stillCurrent(before));
        SettingsBackup undo = plan.undo(after);
        assertEquals(Collections.emptySet(), undo.changes.get(Prefs.AB_PINS));
        assertEquals(0, ((JSONObject) undo.changes.get(SettingsBackup.OVERRIDES)).length());
        assertNull(Prefs.reviewUndo(null));
    }
}
