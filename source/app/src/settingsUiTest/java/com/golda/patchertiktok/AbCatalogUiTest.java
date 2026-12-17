package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HeaderViewListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** UI exercises use only a local catalogue and per-test Android storage. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AbCatalogUiTest {
    private static final String BOOL = "feed_support_3x_speed";
    private static final String NUMBER = "background_play_enable";
    private static final String JSON = "qa_video_settings";
    private ActivityController<ModSettingsActivity> lifecycle;
    private ModSettingsActivity activity;
    private View decor;
    private Map<String, String> flags;
    private Map<String, Object> defaults;

    @Before public void setup() {
        AbLab.resetForTest();
        lifecycle = Robolectric.buildActivity(ModSettingsActivity.class);
        activity = lifecycle.get();
        activity.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        lifecycle.setup();
        decor = activity.getWindow().getDecorView();
        flags = AbLab.catalogue();
        defaults = AbOverrides.values();
        Prefs.set(Prefs.AB_LAB, true);
        settle();
    }

    @After public void close() {
        if (lifecycle != null) lifecycle.close();
        if (defaults != null) defaults.clear();
        AbLab.resetForTest();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        do {
            settle();
            if (done.getAsBoolean()) return;
            Thread.sleep(12);
        } while (System.nanoTime() < end);
        fail("No matching A/B view after the search");
    }

    private static View find(View view, Predicate<View> match) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (match.test(view)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View result = find(group.getChildAt(i), match);
                if (result != null) return result;
            }
        }
        return null;
    }

    private View label(String text) {
        // A pasted key also appears in the search field before the worker has returned.
        return find(decor, v -> v instanceof TextView && !(v instanceof EditText)
                && text.contentEquals(((TextView) v).getText()));
    }

    private void tap(View target) {
        assertNotNull(target);
        while (!target.isClickable() && target.getParent() instanceof View) target = (View) target.getParent();
        assertTrue(target.performClick());
        settle();
    }

    private void tap(S key) { tap(label(I18n.get(key))); }

    private void icon(S key) {
        tap(find(decor, v -> I18n.get(key).equals(v.getContentDescription())));
    }

    private ListView list() {
        return (ListView) find(decor, v -> v instanceof ListView);
    }

    private int count() {
        return ((HeaderViewListAdapter) list().getAdapter()).getWrappedAdapter().getCount();
    }

    private EditText input() {
        return (EditText) find(decor, v -> v instanceof EditText);
    }

    private void open() throws Exception {
        // The fixture represents flags already loaded on startup, without a pending restart.
        Prefs.refreshStartSnapshot();
        Prefs.notifyExternalChange();
        settle();
        tap(S.SECTION_LAB);
        tap(S.AB_LAB_OPEN);
        await(() -> list() != null && label(I18n.get(S.AB_LAB_LOADING)) == null);
        assertNotNull(label(I18n.get(S.AB_LAB_TITLE)));
    }

    private void capture(String name) throws Exception {
        String path = System.getProperty("settings.screens");
        if (path == null || path.isEmpty()) return;
        File dir = new File(path);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Bitmap frame = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(frame));
        File file = new File(dir, name + "-api" + android.os.Build.VERSION.SDK_INT + ".png");
        try (FileOutputStream stream = new FileOutputStream(file)) {
            assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            frame.recycle();
        }
    }

    private void examples() {
        flags.put("add_comments_to_favorites", "I:0");
        flags.put(NUMBER, "I:0");
        flags.put("comment_by_shooting", "I:0");
        flags.put("comment_enable_live_photo", "I:0");
        flags.put("comment_sort_opt_style", "I:1");
        flags.put("enable_pip_feed", "I:0");
        flags.put(BOOL, "Z:false");
        flags.put("feed_title_timestamp_trial", "S:v2");
        flags.put("fyp_auto_scroll", "I:0");
        flags.put("long_press_speed_up_enable", "Z:true");
        flags.put("long_press_speed_up_lock", "I:0");
        defaults.put("add_comments_to_favorites", 3);
        defaults.put("comment_by_shooting", 1);
        defaults.put("comment_sort_opt_style", 2);
        AbLab.observe("comment_enable_live_photo", 'I', "1");
        AbLab.observe(NUMBER, 'I', "0");
        AbLab.set(NUMBER, 'I', "1");
        AbLab.set(BOOL, 'Z', "true");
    }

    private View item(String key) {
        return find(decor, v -> key.equals(v.getTag()) && v.isClickable());
    }

    @Test public void draggingTheSwitchAndTappingTheTitleHaveSeparateActions() throws Exception {
        flags.put(BOOL, "Z:false");
        open();
        await(() -> item("switch:" + BOOL) != null);
        View button = item("switch:" + BOOL);
        float dp = button.getResources().getDisplayMetrics().density;
        assertTrue(button.getWidth() >= 48 * dp && button.getHeight() >= 48 * dp);
        SettingsGesture.swipe(list(), button, 1, -42);
        assertNull(AbLab.rawOverride(BOOL));
        assertNull(label(I18n.get(S.AB_LAB_DETAILS)));
        SettingsGesture.swipe(list(), item("switch:" + BOOL), 21, 1);
        await(() -> "Z:true".equals(AbLab.rawOverride(BOOL))
                && item("switch:" + BOOL) != null
                && item("switch:" + BOOL).createAccessibilityNodeInfo().isChecked());
        assertNull(label(I18n.get(S.AB_LAB_DETAILS)));
        SettingsGesture.swipe(list(), item("switch:" + BOOL), -21, 0);
        await(() -> AbLab.rawOverride(BOOL) == null && item("switch:" + BOOL) != null);
        SettingsGesture.swipe(list(), item(BOOL), 0, 0);
        assertNotNull(label(I18n.get(S.AB_LAB_DETAILS)));
        assertNull(AbLab.rawOverride(BOOL));
        assertFalse(Prefs.restartPending());
    }

    @Test public void quickSwitchRestoresTheModuleAndOnlyResetsOneFlag() throws Exception {
        flags.put(BOOL, "Z:false");
        defaults.put(BOOL, 1);
        flags.put(NUMBER, "I:0");
        flags.put("comment_sort_opt_style", "I:1");
        open();
        await(() -> item("switch:" + BOOL) != null);
        assertNull(item("switch:comment_sort_opt_style"));
        assertTrue(item("switch:" + BOOL).createAccessibilityNodeInfo().isChecked());
        tap(item("switch:" + BOOL));
        await(() -> "Z:false".equals(AbLab.rawOverride(BOOL))
                && !item("switch:" + BOOL).createAccessibilityNodeInfo().isChecked());
        tap(item("switch:" + BOOL));
        await(() -> AbLab.rawOverride(BOOL) == null && item("switch:" + BOOL).createAccessibilityNodeInfo().isChecked());
        assertFalse(Prefs.restartPending());
        tap(item("switch:" + NUMBER));
        await(() -> "I:1".equals(AbLab.rawOverride(NUMBER)));
        tap(S.AB_LAB_FILTER_CUSTOM);
        await(() -> item("reset:" + NUMBER) != null);
        assertEquals(1, count());
        tap(item("reset:" + NUMBER));
        await(() -> count() == 0 && label(I18n.get(S.AB_LAB_NO_CHANGES)) != null);
        assertEquals(0, AbLab.overrideCount());
        assertFalse(Prefs.restartPending());
    }

    @Test public void pageMoreAndPinAResultWithoutChangingItsValue() throws Exception {
        flags.put(BOOL, "Z:false");
        for (int i = 0; i < 250; i++) flags.put("sample_" + (1000 + i), "I:" + i);
        open();
        tap(S.AB_LAB_FILTER_ALL);
        await(() -> count() == AbFlagSearch.CAP);
        list().setSelection(AbFlagSearch.CAP);
        await(() -> label(I18n.get(S.AB_SHOW_MORE)) != null);
        tap(S.AB_SHOW_MORE);
        await(() -> count() == 251);
        assertTrue(list().getFirstVisiblePosition() > 0);
        input().setText("sample_1249");
        await(() -> item("sample_1249") != null && count() == 1);
        tap(item("sample_1249"));
        icon(S.AB_PIN);
        assertTrue(Prefs.abPins().contains("sample_1249"));
        icon(S.CLOSE_PANEL);
        assertEquals("sample_1249", input().getText().toString());
        tap(S.AB_LAB_FILTER_FEATURED);
        await(() -> count() == 2 && label(I18n.get(S.AB_PINNED)) != null);
        assertEquals("sample_1249", ((AbFlagSearch.Hit) list().getItemAtPosition(1)).key);
        capture("ab-pinned-ru");
        tap(item("sample_1249"));
        icon(S.AB_UNPIN);
        icon(S.CLOSE_PANEL);
        await(() -> count() == 1 && item("sample_1249") == null);
        assertFalse(Prefs.restartPending());
        assertTrue(AbLab.overrides().isEmpty());
    }

    @Test public void staleControlsCannotOverwriteAnExternallyChangedFlag() throws Exception {
        flags.put(BOOL, "Z:false");
        open();
        await(() -> item("switch:" + BOOL) != null);
        View stale = item("switch:" + BOOL);
        AbLab.set(BOOL, 'Z', "false");
        assertTrue(stale.performClick());
        assertEquals("Z:false", AbLab.overrideOf(BOOL));
    }

    @Test public void explicitRetryOffersRestartAndRetainsTheSavedFlag() throws Exception {
        flags.put(BOOL, "Z:false");
        AbLab.set(BOOL, 'Z', "true");
        java.lang.reflect.Field held = AbLab.class.getDeclaredField("heldBack");
        held.setAccessible(true);
        held.setBoolean(null, true);
        open();
        await(() -> item(BOOL) != null);
        assertNull(item("switch:" + BOOL));
        assertFalse(Prefs.restartPending());
        tap(S.AB_LAB_APPLY_AGAIN);
        await(() -> item("switch:" + BOOL) != null);
        assertTrue(Prefs.restartPending());
        assertNotNull(label(I18n.get(S.RESTART)));
        assertNull(label(I18n.get(S.AB_LAB_APPLY_AGAIN)));
        assertEquals("Z:true", AbLab.overrideOf(BOOL));
    }

    @Test public void staleRowsCannotChangeFlagsAndHoldbackCannotBeClearedByEditing() throws Exception {
        flags.put(BOOL, "Z:false");
        open();
        await(() -> item("switch:" + BOOL) != null);
        View stale = item("switch:" + BOOL);
        input().setText("unrelated");
        assertTrue(stale.performClick());
        assertEquals(0, AbLab.overrideCount());
        await(() -> count() == 0);
        java.lang.reflect.Field held = AbLab.class.getDeclaredField("heldBack");
        held.setAccessible(true);
        held.setBoolean(null, true);
        AbLab.set(BOOL, 'Z', "true");
        assertTrue(AbLab.heldBack());
        AbLab.clear(BOOL);
        assertTrue(AbLab.heldBack());
        input().setText("");
        await(() -> item(BOOL) != null);
        assertNull(item("switch:" + BOOL));
    }

    @Test public void namedVariantsKeepAutomaticAndManualModesSeparate() throws Exception {
        String lock = "long_press_speed_up_lock";
        flags.put(lock, "I:0");
        defaults.put(lock, 120);
        flags.put("comment_auto_translation_consumer_style", "I:0");
        AbLab.set("comment_auto_translation_consumer_style", 'I', "2");
        open();
        await(() -> item(lock) != null);
        assertNull(item("switch:" + lock));
        tap(item(lock));
        assertNull(label("120"));
        assertNotNull(label(I18n.get(S.AB_MANUAL)));
        capture("ab-variant-ru");
        tap(S.AB_LAB_OFF);
        await(() -> "I:0".equals(AbLab.rawOverride(lock)) && label(I18n.get(S.AB_STATE_OFF)) != null);
        tap(item(lock));
        tap(S.AB_MANUAL);
        assertEquals("0", input().getText().toString());
        input().setText("45");
        tap(S.AB_LAB_SAVE);
        await(() -> "I:45".equals(AbLab.rawOverride(lock)));
        tap(S.AB_LAB_FILTER_CUSTOM);
        await(() -> item("reset:" + lock) != null);
        assertNotNull(label(I18n.get(S.AB_TRANSLATE_ALL)));
        tap(item(lock));
        tap(S.AB_AUTO);
        await(() -> item(lock) == null && count() == 1);
        assertNull(AbLab.rawOverride(lock));
        assertEquals("I:2", AbLab.rawOverride("comment_auto_translation_consumer_style"));
    }

    @Test public void searchRemainsReachableWhenBrowsingALargeCatalogue() throws Exception {
        examples();
        for (int i = 0; i < 22_000; i++) flags.put("video_sample_" + i, "I:" + i);
        open();
        await(() -> item(NUMBER) != null);
        assertFalse(Prefs.restartPending());
        assertNull("A refresh before the first animation frame must cancel the restart bar",
                label(I18n.get(S.RESTART)));
        assertNull("A technical key should not be printed in the list", label(NUMBER));
        assertNull(label("Мод · 0 → 3"));
        assertNotNull(label("Фоновое воспроизведение"));
        assertNull(find(decor, v -> v instanceof TextView && ((TextView) v).getText().toString().contains("22011")));
        capture("ab-catalog-ru");
        tap(S.AB_LAB_FILTER_ALL);
        await(() -> count() == AbFlagSearch.CAP && list().getChildCount() > 2);
        assertTrue("The whole capped page was inflated", list().getChildCount() < 24);
        list().setSelection(150);
        settle();
        android.graphics.Rect visible = new android.graphics.Rect();
        assertTrue(input().getGlobalVisibleRect(visible));
        assertEquals(input().getHeight(), visible.height());
        input().setText("video_sample_21999");
        await(() -> item("video_sample_21999") != null && count() == 1);
        assertNotNull(label(String.format(I18n.get(S.AB_LAB_FOUND), 1)));
        assertEquals(2, AbLab.overrideCount());
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void choosingABooleanDoesNotCloseTheCatalogueOrLoseTheActiveFilter() throws Exception {
        examples();
        open();
        tap(S.AB_LAB_FILTER_CUSTOM);
        await(() -> count() == 2 && item(BOOL) != null);
        for (S id : new S[]{S.AB_LAB_FILTER_FEATURED, S.AB_LAB_FILTER_CUSTOM, S.AB_LAB_FILTER_ALL}) {
            View tab = label(I18n.get(id));
            android.graphics.Rect visible = new android.graphics.Rect();
            assertTrue(id.name(), tab.getGlobalVisibleRect(visible));
            assertEquals(id.name(), tab.getWidth(), visible.width());
        }
        capture("ab-changes-compact-ru");
        tap(item(BOOL));
        assertNull(label(BOOL));
        capture("ab-boolean-compact-ru");
        tap(S.AB_LAB_DETAILS);
        assertNotNull(label(BOOL));
        capture("ab-boolean-details-ru");
        tap(S.AB_LAB_HIDE_DETAILS);
        assertNull(label(BOOL));
        tap(S.AB_LAB_OFF);
        await(() -> "Z:false".equals(AbLab.rawOverride(BOOL)) && item(BOOL) != null);
        assertNotNull(label(I18n.get(S.AB_LAB_TITLE)));
        assertTrue(label(I18n.get(S.AB_LAB_FILTER_CUSTOM)).isSelected());
        await(() -> item(BOOL) != null && item(BOOL).getContentDescription().toString()
                .contains(I18n.get(S.AB_LAB_CUSTOM_BADGE)));
        assertNull(label(BOOL));
        tap(item(BOOL));
        tap(S.AB_AUTO);
        await(() -> count() == 1 && item(BOOL) == null);
        assertNull(AbLab.rawOverride(BOOL));
        assertEquals("I:1", AbLab.rawOverride(NUMBER));
    }

    @Test public void choosingTypeFromSheetAndCancellingResetPreserveChanges() throws Exception {
        flags.put(BOOL, "Z:false");
        flags.put(NUMBER, "I:0");
        AbLab.set(NUMBER, 'I', "7");
        open();
        icon(S.AB_LAB_FILTERS);
        tap(S.AB_LAB_FILTER_NUM);
        await(() -> count() == 1 && item(NUMBER) != null);
        assertNull(item(BOOL));
        assertTrue(label(I18n.get(S.AB_LAB_FILTER_NUM)).isSelected());
        icon(S.MORE);
        tap(S.AB_LAB_RESET_ALL);
        tap(label(activity.getString(android.R.string.cancel)));
        assertEquals("I:7", AbLab.rawOverride(NUMBER));
        assertNotNull(label(I18n.get(S.AB_LAB_TITLE)));
        tap(item(NUMBER));
        input().setText("");
        tap(S.AB_LAB_SAVE);
        assertEquals("", input().getText().toString());
        assertEquals("I:7", AbLab.rawOverride(NUMBER));
        assertNotNull(label(String.format(I18n.get(S.AB_LAB_INVALID), "INT")));
        input().setText("8");
        tap(S.AB_LAB_SAVE);
        await(() -> "I:8".equals(AbLab.rawOverride(NUMBER)));
        assertNotNull(label(I18n.get(S.AB_LAB_TITLE)));
    }

    @Test public void cancellingJsonDraftPreservesOriginalAndSearchText() throws Exception {
        String json = "{\"prefetch\":false,\"count\":4,\"language\":\"ru\"}";
        flags.put(JSON, "O:" + json);
        open();
        input().setText(JSON);
        await(() -> item(JSON) != null);
        assertTrue(label(I18n.get(S.AB_LAB_FILTER_ALL)).isSelected());
        tap(item(JSON));
        capture("ab-json-ru");
        tap(S.AB_LAB_RAW_JSON);
        input().setText("{\"unfinished\":");
        tap(S.AB_LAB_SAVE);
        assertEquals("{\"unfinished\":", input().getText().toString());
        assertNotNull(label(String.format(I18n.get(S.AB_LAB_INVALID), "JSON")));
        icon(S.CLOSE_PANEL);
        assertEquals(JSON, input().getText().toString());
        assertNull(AbLab.rawOverride(JSON));
        input().setText("");
        tap(S.AB_LAB_FILTER_CUSTOM);
        await(() -> label(I18n.get(S.AB_LAB_NO_CHANGES)) != null);
    }

    @Test public void catalogueOnlyHidesHintsOnKnownKeysAndKeepsTheSearchableDescription() {
        String key = "long_press_speed_up_lock";
        String original = AbLabCatalog.describe(key, java.util.Locale.US);
        assertTrue(original.contains("2x"));
        assertTrue(original.contains("(120 = on)"));
        assertEquals("Lock 2× speed", AbCatalogUi.listTitle(key, original));
        assertEquals("Режим (PiP)", AbCatalogUi.listTitle("enable_pip_feed", "Режим (PiP) (1 = вкл)"));
        assertEquals("Сортировка", AbCatalogUi.listTitle("comment_sort_opt_style", "Сортировка (2 = все варианты)"));
        assertEquals("Режим (PiP)", AbCatalogUi.listTitle("enable_pip_feed", "Режим (PiP)"));
        assertEquals("custom 3x (1 = on)", AbCatalogUi.listTitle("qa_unknown", "custom 3x (1 = on)"));
        assertEquals(original, AbLabCatalog.describe(key, java.util.Locale.US));
        assertEquals("true", AbCatalogUi.moduleValue('Z', "I:2"));
    }

    @Test public void emptyStringsAndEmojiAreNeverShownAsMissingOrSplitSurrogates() {
        assertEquals("\"\"", AbCatalogUi.compact("", 8));
        assertEquals("—", AbCatalogUi.compact(null, 8));
        assertEquals("a…", AbCatalogUi.compact("a\uD83D\uDE03b", 2));
        assertEquals("true", AbCatalogUi.moduleValue('Z', "I:1"));
        assertEquals("0", AbCatalogUi.moduleValue('I', "Z:false"));
        assertNull(AbCatalogUi.moduleValue('O', "S:ignored"));
    }
}
