package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

public class SettingsBackupTest {
    private static JSONObject copy() throws org.json.JSONException {
        return new JSONObject().put("module", "TiktokPatchXposed").put("version", 1);
    }

    @Test public void exportRoundTripsAndExcludesDeviceAndUpdateCache() throws org.json.JSONException {
        JSONObject exported = new JSONObject(Prefs.export());
        assertEquals("TiktokPatchXposed", exported.getString("module"));
        assertEquals(1, exported.getInt("version"));
        assertFalse(exported.has(Prefs.ANDROID_ID));
        assertFalse(exported.has(Prefs.UPDATE_URL));
        assertFalse(exported.has(Prefs.UPDATE_CODE));
        assertFalse(exported.has(Prefs.UPDATE_LAST_CHECK));
        assertFalse(exported.has(Prefs.FONT_FILE));
        assertTrue(Prefs.reviewBackup(exported.toString()).changes.isEmpty());
        assertTrue(Prefs.reviewBackup("\uFEFF" + exported).changes.isEmpty());
    }

    @Test public void previewingAFileCannotAlterCurrentPreferences() throws org.json.JSONException {
        String words = Prefs.text(Prefs.FILTER_WORDS);
        boolean photos = Prefs.on(Prefs.HIDE_PHOTOS);
        String json = copy().put(Prefs.FILTER_WORDS, words + "#новое").put(Prefs.HIDE_PHOTOS, !photos)
                .put(Prefs.ANDROID_ID, "not-a-setting").put("future_setting", true).toString();
        SettingsBackup backup = Prefs.reviewBackup(json);
        assertEquals(2, backup.changes.size());
        assertEquals(!photos, backup.changes.get(Prefs.HIDE_PHOTOS));
        assertEquals(words + "#новое", backup.changes.get(Prefs.FILTER_WORDS));
        assertEquals(photos, Prefs.on(Prefs.HIDE_PHOTOS));
        assertEquals(words, Prefs.text(Prefs.FILTER_WORDS));
        assertFalse(backup.changes.containsKey(Prefs.ANDROID_ID));
        assertFalse(backup.changes.containsKey("future_setting"));
    }

    @Test public void pre443CopiesInheritTheStorySwitchUnlessTheyExplicitlySetHighlights() throws org.json.JSONException {
        JSONObject current = copy().put(Prefs.GHOST_STORIES, false).put(Prefs.GHOST_HIGHLIGHTS, false);
        JSONObject old = copy().put(Prefs.GHOST_STORIES, true);
        old.remove("version");
        SettingsBackup migrated = SettingsBackup.parse(old.toString(), current);
        assertEquals(true, migrated.changes.get(Prefs.GHOST_HIGHLIGHTS));
        old.put(Prefs.GHOST_HIGHLIGHTS, false);
        assertFalse(SettingsBackup.parse(old.toString(), current).changes.containsKey(Prefs.GHOST_HIGHLIGHTS));
    }

    @Test public void invalidTypesNeverTurnSwitchesOffOrResetExistingValues() throws org.json.JSONException {
        for (String invalid : new String[]{null, "", "{}", "[]", "{", "null", copy().toString(),
                copy().put("future_only", 7).toString(), copy().put("version", 2).put(Prefs.ADS, false).toString(),
                copy().put("module", "Other").put(Prefs.ADS, false).toString(),
                copy().put(Prefs.LIVE, false).put(Prefs.ADS, "not a boolean").toString(),
                copy().put(Prefs.SPEEDS, 123).toString(), copy().put(Prefs.REGION, "ZZ").toString(),
                copy().put(Prefs.OLD_VIDEO_HOURS, -1).toString(), copy().put(Prefs.OLD_VIDEO_DAYS, 0).toString(),
                copy().put(Prefs.OLD_VIDEO_DAYS, 4294967296L).toString(),
                copy().put(Prefs.FILTER_MIN_LIKES, 1.5).toString(), copy().put(Prefs.ADS, JSONObject.NULL).toString(),
                copy().put(Prefs.ADS, true) + "trailing data"}) {
            assertNull(invalid, Prefs.reviewBackup(invalid));
        }
        assertNull(Prefs.reviewBackup(" ".repeat(SettingsBackup.LIMIT + 1)));
    }

    @Test public void onlyChangedValuesAreWrittenUnderTheirOriginalAndroidTypes() throws org.json.JSONException {
        JSONObject current = copy().put(Prefs.OLD_VIDEO_DAYS, 90).put(Prefs.FILTER_MIN_LIKES, 0L)
                .put(Prefs.ADS, true).put(Prefs.REGION, "de").put(Prefs.SPEEDS, "1,2").put(Prefs.LIVE, false);
        JSONObject imported = copy().put(Prefs.OLD_VIDEO_DAYS, 7).put(Prefs.FILTER_MIN_LIKES, 500)
                .put(Prefs.ADS, false).put(Prefs.REGION, " FR ").put(Prefs.SPEEDS, "1,2");
        SettingsBackup backup = SettingsBackup.parse(imported.toString(), current);
        assertEquals(4, backup.changes.size());
        Map<String, Object> output = new HashMap<>();
        assertTrue(backup.write(storage(output, true)));
        assertEquals(7, output.get(Prefs.OLD_VIDEO_DAYS));
        assertEquals(500L, output.get(Prefs.FILTER_MIN_LIKES));
        assertEquals("fr", output.get(Prefs.REGION));
        assertEquals(false, output.get(Prefs.ADS));
        assertFalse(output.containsKey(Prefs.SPEEDS));
        assertFalse(output.containsKey(Prefs.LIVE));
        assertEquals(4, output.size());
        assertFalse(backup.write(storage(new HashMap<>(), false)));
    }

    @Test public void oldLocalListsAndLanguageTagsAreKeptVerbatim() throws org.json.JSONException {
        JSONObject old = copy().put(Prefs.SPEEDS, "1,2").put(Prefs.TRANSLATE_EXCLUDE, "EN-us, ru; pt_BR");
        SettingsBackup result = SettingsBackup.parse(old.toString(),
                copy().put(Prefs.SPEEDS, "").put(Prefs.TRANSLATE_EXCLUDE, "ru"));
        assertEquals("1,2", result.changes.get(Prefs.SPEEDS));
        assertEquals("EN-us, ru; pt_BR", result.changes.get(Prefs.TRANSLATE_EXCLUDE));
    }

    @Test public void missingOverridesAreKeptAndMalformedOnesRejectTheWholeBackup() throws org.json.JSONException {
        JSONObject before = copy().put(Prefs.LIVE, true)
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("example", "Z:true"));
        JSONObject input = copy().put(Prefs.LIVE, false);
        assertEquals(1, SettingsBackup.parse(input.toString(), before).changes.size());
        input.put(SettingsBackup.OVERRIDES, new JSONObject().put("example", "Z:true"));
        assertEquals(1, SettingsBackup.parse(input.toString(), before).changes.size());
        input.put(SettingsBackup.OVERRIDES, new JSONObject().put("example", 42));
        assertNull(SettingsBackup.parse(input.toString(), before));
        input.put(SettingsBackup.OVERRIDES, new JSONObject().put("example", "unknown"));
        assertNull(SettingsBackup.parse(input.toString(), before));
        input.put(SettingsBackup.OVERRIDES, new JSONObject());
        assertEquals(2, SettingsBackup.parse(input.toString(), before).changes.size());
    }

    @Test public void typedFlagValuesAreValidatedBeforeAnyBackupIsApplied() throws Exception {
        JSONObject before = copy().put(Prefs.LIVE, true)
                .put(SettingsBackup.OVERRIDES, new JSONObject().put("menu_label", "S:Title"));
        for (String invalid : new String[]{"Z:broken", "Z:", "I:1.75", "I:2147483648",
                "J:9223372036854775808", "D:NaN", "F:1e90", "D:-Infinity"}) {
            JSONObject input = copy().put(Prefs.LIVE, false)
                    .put(SettingsBackup.OVERRIDES, new JSONObject().put("menu_label", "S:New").put("other", invalid));
            assertNull(invalid, SettingsBackup.parse(input.toString(), before));
        }
        for (String valid : new String[]{"Z:false", "Z:true", "Z:1", "Z:0", "I:-4", "J:4294967296",
                "D:1.25", "F:0.125", "S:", "S:  with spaces  "}) {
            JSONObject input = copy().put(SettingsBackup.OVERRIDES, new JSONObject().put("test", valid));
            assertNotNull(valid, SettingsBackup.parse(input.toString(), before));
        }
    }

    private static SharedPreferences storage(Map<String, Object> written, boolean commit) {
        ClassLoader loader = SettingsBackupTest.class.getClassLoader();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(loader,
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    if ("commit".equals(method.getName())) return commit;
                    if (!method.getName().startsWith("put")) throw new AssertionError(method);
                    written.put((String) args[0], args[1]);
                    return proxy;
                });
        return (SharedPreferences) Proxy.newProxyInstance(loader, new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    if (!"edit".equals(method.getName())) throw new AssertionError(method);
                    return editor;
                });
    }
}
