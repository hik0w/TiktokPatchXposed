package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Real module import/export against an in-memory Android preferences contract. */
public class SettingsMigrationTest {
    private final Map<String, Object> data = new HashMap<>();
    private final Map<String, Object> prior = new HashMap<>();
    private SharedPreferences store;
    private int writes;
    private boolean commitSucceeds = true;

    private static Field field(String name) throws Exception {
        Field field = Prefs.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Before public void attach() throws Exception {
        for (String name : new String[]{"preferences", "startSnapshot", "region", "oldVideoDays",
                "oldVideoHours", "rules", "FLAGS", "TEXTS", "NUMBERS"}) {
            Object value = field(name).get(null);
            prior.put(name, value instanceof Map ? new HashMap<>((Map<?, ?>) value) : value);
        }
        store = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "edit": return editor();
                        case "contains": return data.containsKey(args[0]);
                        case "getString": case "getInt": case "getLong": case "getBoolean":
                            return data.getOrDefault(args[0], args[1]);
                        default: throw new AssertionError(method);
                    }
                });
        data.put(Prefs.GHOST_HIGHLIGHTS, false);
        field("preferences").set(null, store);
        read();
        field("startSnapshot").set(null, Prefs.snapshot());
    }

    @After @SuppressWarnings("unchecked") public void detach() throws Exception {
        for (Map.Entry<String, Object> entry : prior.entrySet()) {
            Field field = field(entry.getKey());
            if (entry.getValue() instanceof Map) {
                Map<Object, Object> target = (Map<Object, Object>) field.get(null);
                target.clear();
                target.putAll((Map<?, ?>) entry.getValue());
            } else {
                field.set(null, entry.getValue());
            }
        }
    }

    private void read() throws Exception {
        Method read = Prefs.class.getDeclaredMethod("read", SharedPreferences.class);
        read.setAccessible(true);
        read.invoke(null, store);
    }

    private SharedPreferences.Editor editor() {
        Map<String, Object> pending = new HashMap<>();
        return (SharedPreferences.Editor) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "putBoolean": case "putString": case "putLong": case "putInt":
                            pending.put((String) args[0], args[1]);
                            return proxy;
                        case "remove":
                            pending.put((String) args[0], null);
                            return proxy;
                        case "commit": case "apply":
                            writes++;
                            for (Map.Entry<String, Object> entry : pending.entrySet()) {
                                if (entry.getValue() == null) data.remove(entry.getKey());
                                else data.put(entry.getKey(), entry.getValue());
                            }
                            return "commit".equals(method.getName()) ? commitSucceeds : null;
                        default: throw new AssertionError(method);
                    }
                });
    }

    private static JSONObject backup() throws Exception {
        return new JSONObject().put("module", "TiktokPatchXposed").put("version", 1);
    }

    @Test public void oldPreferencesAreExpandedOnceAndResetCannotReviveThem() throws Exception {
        data.put(Prefs.EXTRA_FEATURES, false);
        data.put(Prefs.EXTRA_COMMENT_MEDIA, true);
        data.put(Prefs.NO_DOUBLE_TAP_LIKE, true);
        read();
        assertEquals(1, writes);
        for (String key : Prefs.EXTRA_GROUPS) {
            assertEquals(key, key.equals(Prefs.EXTRA_COMMENT_MEDIA), Prefs.on(key));
            assertEquals(key, Prefs.on(key), data.get(key));
        }
        assertEquals("none", Prefs.doubleTapAction());
        assertFalse(Prefs.switches().containsKey(Prefs.EXTRA_FEATURES));
        assertFalse(Prefs.switches().containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        Prefs.setDoubleTapAction("comments");
        Prefs.set(Prefs.EXTRA_GESTURES, true);
        read();
        assertEquals(3, writes);
        assertTrue(Prefs.on(Prefs.EXTRA_GESTURES));
        assertEquals("comments", Prefs.doubleTapAction());
        assertTrue(data.containsKey(Prefs.EXTRA_FEATURES));
        assertTrue(data.containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        Prefs.reset();
        assertFalse(data.containsKey(Prefs.EXTRA_FEATURES));
        assertFalse(data.containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        assertEquals("like", Prefs.doubleTapAction());
        for (String key : Prefs.EXTRA_GROUPS) assertTrue(key, Prefs.on(key));
    }

    @Test public void explicitFalseSurvivesLegacyTrueAndResetIsIdempotent() throws Exception {
        data.put(Prefs.EXTRA_FEATURES, true);
        data.put(Prefs.EXTRA_CHAT_ARCHIVE, false);
        data.put(Prefs.NO_DOUBLE_TAP_LIKE, true);
        data.put(Prefs.DOUBLE_TAP_ACTION, "comments");
        read();
        assertFalse(Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE));
        assertEquals("comments", Prefs.doubleTapAction());
        Prefs.set(Prefs.DOUBLE_TAP_ACTION, false);
        Prefs.set(Prefs.NO_DOUBLE_TAP_LIKE, true);
        Prefs.set(Prefs.EXTRA_FEATURES, true);
        assertEquals("comments", data.get(Prefs.DOUBLE_TAP_ACTION));
        assertFalse(Prefs.switches().containsKey(Prefs.EXTRA_FEATURES));
        assertFalse(Prefs.switches().containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
        assertFalse(Prefs.switches().containsKey(Prefs.DOUBLE_TAP_ACTION));
        for (String key : Prefs.EXTRA_GROUPS) {
            assertTrue(Prefs.importJson(backup().put(key, false).put(Prefs.EXTRA_FEATURES, true).toString()));
            for (String other : Prefs.EXTRA_GROUPS) assertEquals(other, !other.equals(key), Prefs.on(other));
        }
        Prefs.reset();
        Map<String, Object> first = new HashMap<>(data);
        Prefs.reset();
        assertEquals(first, data);
        assertEquals("like", Prefs.doubleTapAction());
        for (String key : Prefs.EXTRA_GROUPS) assertTrue(key, Prefs.on(key));
    }

    @Test public void oldBackupsWorkForBothStatesAndExplicitChoicesAlwaysWin() throws Exception {
        for (boolean legacy : new boolean[]{true, false}) {
            JSONObject old = backup().put(Prefs.EXTRA_FEATURES, legacy).put(Prefs.NO_DOUBLE_TAP_LIKE, legacy);
            old.remove("version");
            assertTrue(Prefs.importJson("\uFEFF" + old));
            for (String key : Prefs.EXTRA_GROUPS) assertEquals(key, legacy, Prefs.on(key));
            assertEquals(legacy ? "none" : "like", Prefs.doubleTapAction());
            old.put(Prefs.EXTRA_FEED_DATE, !legacy).put(Prefs.DOUBLE_TAP_ACTION, "comments");
            assertTrue(Prefs.importJson(old.toString()));
            for (String key : Prefs.EXTRA_GROUPS) {
                assertEquals(key, key.equals(Prefs.EXTRA_FEED_DATE) ? !legacy : legacy, Prefs.on(key));
            }
            assertEquals("comments", Prefs.doubleTapAction());
        }
    }

    @Test public void exportRoundTripsAndPartialImportIsIsolated() throws Exception {
        assertTrue(Prefs.importJson(backup().put(Prefs.EXTRA_GESTURES, false).put(Prefs.DOUBLE_TAP_ACTION, "comments")
                .put(Prefs.FILTER_MIN_LIKES, 500).put(Prefs.OLD_VIDEO_DAYS, 45).put("future", true).toString()));
        assertEquals(500L, data.get(Prefs.FILTER_MIN_LIKES));
        assertEquals(45, data.get(Prefs.OLD_VIDEO_DAYS));
        assertFalse(data.containsKey("future"));
        JSONObject exported = new JSONObject(Prefs.export());
        assertEquals(8, new HashSet<>(Arrays.asList(Prefs.EXTRA_GROUPS)).size());
        for (String key : Prefs.EXTRA_GROUPS) assertEquals(key, !key.equals(Prefs.EXTRA_GESTURES), exported.getBoolean(key));
        assertFalse(exported.has(Prefs.EXTRA_FEATURES));
        assertFalse(exported.has(Prefs.NO_DOUBLE_TAP_LIKE));
        assertEquals("comments", exported.getString(Prefs.DOUBLE_TAP_ACTION));
        Prefs.reset();
        assertTrue(Prefs.importJson(exported.toString()));
        assertFalse(Prefs.on(Prefs.EXTRA_GESTURES));
        assertEquals("comments", Prefs.doubleTapAction());
        assertTrue(Prefs.importJson(backup().put(Prefs.EXTRA_CHAT_ARCHIVE, false).toString()));
        assertFalse(Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE));
        assertFalse(Prefs.on(Prefs.EXTRA_GESTURES));
        assertEquals("comments", Prefs.doubleTapAction());
    }

    @Test public void wrongTypesAndInvalidActionsDoNotCommitEvenEarlierValidChanges() throws Exception {
        for (String key : new String[]{Prefs.EXTRA_FEATURES, Prefs.NO_DOUBLE_TAP_LIKE, Prefs.EXTRA_FAVORITES,
                Prefs.DOUBLE_TAP_ACTION, Prefs.OLD_VIDEO_DAYS, Prefs.FILTER_MIN_LIKES}) {
            for (Object bad : new Object[]{"false", JSONObject.NULL, new JSONObject()}) {
                JSONObject input = backup().put(Prefs.EXTRA_CHAT_ARCHIVE, false).put(key, bad);
                assertFalse(input.toString(), Prefs.importJson(input.toString()));
            }
        }
        for (Object bad : new Object[]{"", "LIKE", "none ", "unknown", true, 1}) {
            JSONObject input = backup().put(Prefs.EXTRA_CHAT_ARCHIVE, false).put(Prefs.DOUBLE_TAP_ACTION, bad);
            assertFalse(input.toString(), Prefs.importJson(input.toString()));
        }
        for (String bad : new String[]{null, "", "null", "[]", "{}", backup().toString(),
                backup().put("version", 2).put(Prefs.EXTRA_GESTURES, false).toString(),
                backup().put("module", "other").put(Prefs.EXTRA_GESTURES, false).toString(),
                backup().put(Prefs.DOUBLE_TAP_ACTION, "comments") + "tail",
                backup().put(Prefs.DOUBLE_TAP_ACTION, "comments") + "\0tail",
                backup().put(Prefs.OLD_VIDEO_DAYS, 0).toString(),
                backup().put(Prefs.OLD_VIDEO_HOURS, 2147483648L).toString(),
                backup().put(Prefs.SPEEDS, 5).toString(),
                backup().put(Prefs.FILTER_MIN_VIEWS, 1.75).toString()}) {
            assertFalse(bad, Prefs.importJson(bad));
        }
        assertEquals(0, writes);
        assertTrue(Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE));
    }

    @Test public void importNormalizesBothRegionsAndPreservesExplicitOff() throws Exception {
        assertTrue(Prefs.importJson(backup().put(Prefs.REGION, " DE ").put(Prefs.FEED_REGION, " Us ")
                .put(Prefs.FEED_REGION_OWN, true).toString()));
        assertEquals("de", Prefs.region());
        assertEquals("us", Prefs.feedRegion());
        assertEquals("de", data.get(Prefs.REGION));
        assertEquals("us", data.get(Prefs.FEED_REGION));
        assertTrue(Prefs.importJson(backup().put(Prefs.REGION, "").toString()));
        assertEquals("", Prefs.region());
        assertEquals("us", Prefs.feedRegion());
        assertTrue(Prefs.importJson(backup().put(Prefs.FEED_REGION, "  ").toString()));
        assertEquals("", Prefs.feedRegion());
        assertEquals("", data.get(Prefs.FEED_REGION));
    }

    @Test public void unknownRegionRejectsTheWholeDocumentBeforeCommit() throws Exception {
        assertTrue(Prefs.importJson(backup().put(Prefs.REGION, "fr").put(Prefs.FEED_REGION, "gb")
                .put(Prefs.FEED_REGION_OWN, true).toString()));
        int committed = writes;
        Map<String, Object> initial = new HashMap<>(data);
        for (String region : new String[]{Prefs.REGION, Prefs.FEED_REGION}) {
            for (String invalid : new String[]{"zz", " deX ", "001"}) {
                assertFalse(Prefs.importJson(backup().put(Prefs.EXTRA_FEATURES, false)
                        .put(Prefs.DOUBLE_TAP_ACTION, "comments").put(region, invalid).toString()));
                assertEquals(committed, writes);
                assertEquals(initial, data);
                assertEquals("fr", Prefs.region());
                assertEquals("gb", Prefs.feedRegion());
            }
        }
    }

    @Test public void oldStoriesAndExplicitHighlightsStillImportAndFailedWritesAreReported() throws Exception {
        assertTrue(Prefs.importJson(backup().put(Prefs.GHOST_STORIES, true).toString()));
        assertTrue(Prefs.on(Prefs.GHOST_HIGHLIGHTS));
        assertTrue(Prefs.importJson(backup().put(Prefs.GHOST_STORIES, true).put(Prefs.GHOST_HIGHLIGHTS, false).toString()));
        assertFalse(Prefs.on(Prefs.GHOST_HIGHLIGHTS));
        commitSucceeds = false;
        assertFalse(Prefs.importJson(backup().put(Prefs.EXTRA_CHAT_ARCHIVE, false).toString()));
        assertEquals(data.get(Prefs.EXTRA_CHAT_ARCHIVE), Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE));
    }

    @Test public void aGestureChangeIsImmediateAndNeverRequiresRestart() throws Exception {
        for (String mode : new String[]{"comments", "none", "like"}) {
            Prefs.setDoubleTapAction(mode);
            assertEquals(mode, Prefs.doubleTapAction());
            assertEquals(mode, data.get(Prefs.DOUBLE_TAP_ACTION));
            assertFalse(Prefs.restartPending());
        }
        Prefs.setDoubleTapAction(null);
        Prefs.setDoubleTapAction("other");
        assertEquals("like", Prefs.doubleTapAction());
        data.put(Prefs.DOUBLE_TAP_ACTION, "unknown");
        read();
        assertEquals("none", Prefs.doubleTapAction());
        data.put(Prefs.DOUBLE_TAP_ACTION, true);
        read();
        assertEquals("none", Prefs.doubleTapAction());
    }

    @Test public void eachGroupChangesOnlyItsOwnFlagsAndRestartState() throws Exception {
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
        Map<String, Object> previous = new HashMap<>(AbOverrides.values());
        try {
            Map<String, Object> defaults = collect();
            for (String[] group : groups) {
                Prefs.set(group[0], false);
                assertTrue(group[0], Prefs.restartPending());
                Map<String, Object> expected = new HashMap<>(defaults);
                for (int i = 1; i < group.length; i++) assertNotNull(group[i], expected.remove(group[i]));
                assertEquals(group[0], expected, collect());
                Prefs.set(group[0], true);
                assertFalse(group[0], Prefs.restartPending());
            }
        } finally {
            AbOverrides.values().clear();
            AbOverrides.values().putAll(previous);
        }
    }

    private static Map<String, Object> collect() throws Exception {
        Method method = AbOverrides.class.getDeclaredMethod("collect");
        method.setAccessible(true);
        AbOverrides.values().clear();
        method.invoke(null);
        return new HashMap<>(AbOverrides.values());
    }
}
