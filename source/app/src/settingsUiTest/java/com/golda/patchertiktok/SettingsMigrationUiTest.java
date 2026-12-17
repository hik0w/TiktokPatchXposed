package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/** Exercise upgrades in an isolated Android preference store. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
public class SettingsMigrationUiTest {
    private Context context;
    private SharedPreferences prefs;

    @Before public void setup() throws Exception {
        detach();
        context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
    }

    @After public void close() throws Exception {
        if (Prefs.loaded()) Prefs.reset();
        detach();
    }

    // Prefs.load normally runs once per process. Each test simulates a fresh installation.
    private static void detach() throws Exception {
        Field store = Prefs.class.getDeclaredField("preferences");
        store.setAccessible(true);
        store.set(null, null);
        AbLab.resetForTest();
    }

    @Test public void gestureRestoreIsPartialAndDoesNotTouchTheRegionOrLab() throws Exception {
        prefs.edit().putBoolean(Prefs.BLOCK_HOLD_REPOST, true)
                .putString(Prefs.DOUBLE_TAP_ACTION, "comments").putString(Prefs.REGION, "fr")
                .putString(Prefs.FEED_REGION, "by").putBoolean(Prefs.FEED_REGION_OWN, true)
                .putBoolean(Prefs.HIDE_SPOOF_REGION, true).commit();
        Prefs.load(context);
        Prefs.pinAb("sample_pin", true);
        String restore = "{\"module\":\"TiktokPatchXposed\",\"version\":1,\"block_hold_repost\":false,\"double_tap_action\":\"none\"}";
        SettingsBackup plan = Prefs.reviewBackup(restore);
        assertNotNull(plan);
        assertEquals(2, plan.changes.size());
        assertTrue(Prefs.applyBackup(plan));
        assertFalse(Prefs.on(Prefs.BLOCK_HOLD_REPOST));
        assertEquals("none", Prefs.doubleTapAction());
        assertEquals("fr", Prefs.region());
        assertTrue(Prefs.on(Prefs.FILTER_LANGUAGE));
        assertTrue(prefs.getBoolean(Prefs.FILTER_LANGUAGE, false));
        assertEquals("by", Prefs.feedRegion());
        assertEquals(java.util.Collections.singleton("sample_pin"), Prefs.abPins());
        assertTrue(Prefs.reviewBackup(restore).changes.isEmpty());
    }

    @Test public void staleReviewAndStaleUndoLeaveAllOtherKeysAlone() throws Exception {
        Prefs.load(context);
        Prefs.set(Prefs.HIDE_PHOTOS, false);
        Prefs.setText(Prefs.FILTER_WORDS, "before");
        String input = new JSONObject().put("module", "TiktokPatchXposed")
                .put(Prefs.HIDE_PHOTOS, true).put(Prefs.FILTER_WORDS, "after").toString();
        SettingsBackup plan = Prefs.reviewBackup(input);
        Prefs.setText(Prefs.FILTER_WORDS, "manual");
        assertFalse(Prefs.applyBackup(plan));
        assertFalse(Prefs.on(Prefs.HIDE_PHOTOS));
        assertEquals("manual", Prefs.text(Prefs.FILTER_WORDS));
        plan = Prefs.reviewBackup(input);
        assertTrue(Prefs.applyBackup(plan));
        SettingsBackup undo = Prefs.reviewUndo(plan);
        Prefs.setText(Prefs.FILTER_WORDS, "manual again");
        assertFalse(Prefs.applyBackup(undo));
        assertTrue(Prefs.on(Prefs.HIDE_PHOTOS));
        assertTrue(Prefs.applyBackup(Prefs.reviewUndo(plan)));
        assertFalse(Prefs.on(Prefs.HIDE_PHOTOS));
        assertEquals("manual again", prefs.getString(Prefs.FILTER_WORDS, null));
    }

    @Test public void upgradePersistsMissingChoicesAndNeverOverwritesAnExplicitChoice() {
        prefs.edit().putBoolean(Prefs.EXTRA_FEATURES, false).putBoolean(Prefs.EXTRA_FAVORITES, true)
                .putBoolean(Prefs.NO_DOUBLE_TAP_LIKE, true).commit();
        SettingsMigration.upgrade(prefs);
        for (String key : Prefs.EXTRA_GROUPS) {
            assertTrue(key, prefs.contains(key));
            assertEquals(key, Prefs.EXTRA_FAVORITES.equals(key), prefs.getBoolean(key, false));
        }
        assertEquals("none", prefs.getString(Prefs.DOUBLE_TAP_ACTION, null));
        prefs.edit().putString(Prefs.DOUBLE_TAP_ACTION, "comments").putBoolean(Prefs.EXTRA_GESTURES, true).commit();
        Map<String, ?> before = prefs.getAll();
        SettingsMigration.upgrade(prefs);
        assertEquals(before, prefs.getAll());
        assertTrue(prefs.contains(Prefs.EXTRA_FEATURES));
        assertTrue(prefs.contains(Prefs.NO_DOUBLE_TAP_LIKE));
    }

    @Test public void missingValuesUseTheOldDefaultsAndDamagedActionsCannotCauseLikes() {
        SettingsMigration.upgrade(prefs);
        assertTrue(prefs.getAll().isEmpty());
        assertEquals("like", SettingsMigration.readAction(prefs));
        prefs.edit().putString(Prefs.NO_DOUBLE_TAP_LIKE, "broken").commit();
        SettingsMigration.upgrade(prefs);
        assertEquals("none", SettingsMigration.readAction(prefs));
        prefs.edit().putBoolean(Prefs.DOUBLE_TAP_ACTION, true).commit();
        assertEquals("none", SettingsMigration.readAction(prefs));
        prefs.edit().putString(Prefs.DOUBLE_TAP_ACTION, "future-mode").commit();
        assertEquals("none", SettingsMigration.readAction(prefs));
    }

    @Test public void explicitFalseSurvivesLegacyTrueAndResetIsIdempotent() {
        prefs.edit().putBoolean(Prefs.EXTRA_FEATURES, true).putBoolean(Prefs.EXTRA_CHAT_ARCHIVE, false)
                .putBoolean(Prefs.NO_DOUBLE_TAP_LIKE, true).putString(Prefs.DOUBLE_TAP_ACTION, "comments").commit();
        Prefs.load(context);
        assertFalse(Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE));
        assertEquals("comments", Prefs.doubleTapAction());
        Prefs.set(Prefs.DOUBLE_TAP_ACTION, false);
        Prefs.set(Prefs.NO_DOUBLE_TAP_LIKE, true);
        Prefs.set(Prefs.EXTRA_FEATURES, true);
        assertEquals("comments", prefs.getString(Prefs.DOUBLE_TAP_ACTION, null));
        assertFalse(Prefs.switches().containsKey(Prefs.EXTRA_FEATURES));
        assertFalse(Prefs.switches().containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        assertFalse(Prefs.switches().containsKey(Prefs.DOUBLE_TAP_ACTION));
        Prefs.reset();
        Map<String, ?> first = prefs.getAll();
        Prefs.reset();
        assertEquals(first, prefs.getAll());
        assertEquals("like", Prefs.doubleTapAction());
        for (String key : Prefs.EXTRA_GROUPS) assertTrue(key, Prefs.on(key));
    }

    @Test public void importPreservesExplicitChoicesAndResetDoesNotResurrectOldSwitches() throws Exception {
        prefs.edit().putBoolean(Prefs.EXTRA_FEATURES, false).putBoolean(Prefs.NO_DOUBLE_TAP_LIKE, true).commit();
        Prefs.load(context);
        assertFalse(Prefs.switches().containsKey(Prefs.EXTRA_FEATURES));
        assertFalse(Prefs.switches().containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        assertFalse(Prefs.restartPending());
        assertEquals("none", Prefs.doubleTapAction());
        Prefs.setDoubleTapAction("comments");
        Prefs.setDoubleTapAction("other");
        Prefs.setDoubleTapAction(null);
        assertEquals("comments", prefs.getString(Prefs.DOUBLE_TAP_ACTION, null));
        assertFalse(Prefs.restartPending());
        JSONObject old = new JSONObject().put("module", "TiktokPatchXposed").put(Prefs.EXTRA_FEATURES, true)
                .put(Prefs.EXTRA_AUTO_SCROLL, false).put(Prefs.NO_DOUBLE_TAP_LIKE, false);
        assertTrue(Prefs.applyBackup(Prefs.reviewBackup(old.toString())));
        assertEquals("like", Prefs.doubleTapAction());
        assertTrue(Prefs.restartPending());
        for (String key : Prefs.EXTRA_GROUPS) assertEquals(key, !key.equals(Prefs.EXTRA_AUTO_SCROLL), Prefs.on(key));
        assertTrue(Prefs.reviewBackup(Prefs.export()).changes.isEmpty());
        Prefs.setDoubleTapAction("comments");
        Prefs.reset();
        for (String key : Prefs.EXTRA_GROUPS) assertTrue(key, Prefs.on(key));
        assertEquals("like", Prefs.doubleTapAction());
        assertFalse(prefs.contains(Prefs.EXTRA_FEATURES));
        assertFalse(prefs.contains(Prefs.NO_DOUBLE_TAP_LIKE));
    }

    @Test public void eachGroupControlsOnlyItsOwnDefaultsAndLeavesLabValuesAlone() throws Exception {
        Prefs.load(context);
        Prefs.set(Prefs.AB_LAB, true);
        AbLab.set("background_play_enable", 'I', "0");
        String[][] groups = {
                {Prefs.EXTRA_GESTURES, "long_press_speed_up_enable", "long_press_speed_up_lock",
                        "long_press_quick_comment", "feed_long_press_panel_support_all_type"},
                {Prefs.EXTRA_FAVORITES, "add_comments_to_favorites", "enable_favorite_long_click"},
                {Prefs.EXTRA_COMMENT_MEDIA, "audio_comment_publish", "comment_enable_live_photo", "comment_by_shooting"},
                {Prefs.EXTRA_COMMENT_TOOLS, "comment_sort_opt_style", "comment_hate_opt", "tt_comment_hate_animation_opt"},
                {Prefs.EXTRA_CHAT_ARCHIVE, "inbox_bb_archive_enable"},
                {Prefs.EXTRA_BACKGROUND_PLAY, "background_play_enable"},
                {Prefs.EXTRA_AUTO_SCROLL, "fyp_auto_scroll"},
                {Prefs.EXTRA_FEED_DATE, "feed_title_timestamp_trial"}
        };
        Map<String, Object> defaults = collect();
        try {
            for (String[] group : groups) {
                Prefs.set(group[0], false);
                Map<String, Object> expected = new HashMap<>(defaults);
                for (int i = 1; i < group.length; i++) assertNotNull(group[i], expected.remove(group[i]));
                assertEquals(group[0], expected, collect());
                assertEquals("0", AbLab.overrideValue("background_play_enable", 'I'));
                Prefs.set(group[0], true);
            }
        } finally {
            AbOverrides.values().clear();
            AbLab.resetForTest();
        }
    }

    @Test public void profileLayoutIsOptInAndDisablingItRestoresTheEntireHostGroup() throws Exception {
        Prefs.load(context);
        assertFalse(Prefs.on(Prefs.NEW_PROFILE));
        assertFalse(prefs.contains(Prefs.NEW_PROFILE));
        Prefs.set(Prefs.AB_LAB, true);
        AbLab.set("profile_left_align", 'I', "0");
        Map<String, Object> baseline = collect();
        assertFalse(baseline.containsKey("profile_left_align"));
        assertFalse(baseline.containsKey("profile_bg_in_allow_list"));
        assertFalse(baseline.containsKey("profile_left_align_cta_style_opt"));
        Prefs.set(Prefs.NEW_PROFILE, true);
        Map<String, Object> enabled = collect();
        assertEquals(19, enabled.size() - baseline.size());
        assertEquals(1, enabled.get("profile_left_align"));
        assertEquals(true, enabled.get("profile_left_align_cta_style_opt"));
        assertEquals(3, enabled.get("profile_bg_enable_consumption_group"));
        Prefs.set(Prefs.NEW_PROFILE, false);
        assertEquals(baseline, collect());
        assertEquals("0", AbLab.overrideValue("profile_left_align", 'I'));
        AbOverrides.values().clear();
    }

    @Test public void profileChoiceSurvivesUpgradeAndReviewedImportWhileResetUsesHostLayout() throws Exception {
        prefs.edit().putBoolean(Prefs.NEW_PROFILE, true).commit();
        Prefs.load(context);
        assertTrue(Prefs.on(Prefs.NEW_PROFILE));
        assertFalse(Prefs.restartPending());
        String old = new JSONObject().put("module", "TiktokPatchXposed").put(Prefs.NEW_PROFILE, true).toString();
        Prefs.reset();
        assertFalse(Prefs.on(Prefs.NEW_PROFILE));
        assertTrue(Prefs.restartPending());
        SettingsBackup importPlan = Prefs.reviewBackup(old);
        assertEquals(Boolean.TRUE, importPlan.changes.get(Prefs.NEW_PROFILE));
        assertFalse(Prefs.on(Prefs.NEW_PROFILE));
        assertTrue(Prefs.applyBackup(importPlan));
        assertTrue(Prefs.on(Prefs.NEW_PROFILE));
        assertFalse(Prefs.restartPending());
    }

    @Test public void navigationSurvivesExportAndDoesNotTriggerRestartOrAffectOlderBackups() throws Exception {
        Prefs.load(context);
        String[] keys = {Prefs.DIM_TOP_BAR, Prefs.DIM_BOTTOM_BAR, Prefs.HIDE_FRIENDS_TAB, Prefs.HIDE_CREATE_TAB};
        for (String key : keys) {
            assertFalse(key, Prefs.on(key));
            Prefs.set(key, true);
        }
        assertTrue(Prefs.applyBackup(Prefs.reviewBackup(new JSONObject().put("module", "TiktokPatchXposed")
                .put(Prefs.NEW_PROFILE, false).toString())));
        String saved = Prefs.export();
        Prefs.reset();
        SettingsBackup reviewed = Prefs.reviewBackup(saved);
        assertEquals(keys.length, reviewed.changes.size());
        for (String key : keys) assertFalse(key, Prefs.on(key));
        assertTrue(Prefs.applyBackup(reviewed));
        for (String key : keys) assertTrue(key, Prefs.on(key));
        assertFalse(Prefs.restartPending());
        assertTrue(Prefs.reviewBackup(saved).changes.isEmpty());
    }

    private static Map<String, Object> collect() throws Exception {
        Method collect = AbOverrides.class.getDeclaredMethod("collect");
        collect.setAccessible(true);
        AbOverrides.values().clear();
        collect.invoke(null);
        return new HashMap<>(AbOverrides.values());
    }
}
