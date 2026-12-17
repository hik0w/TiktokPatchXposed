package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Exercise the real settings pages with local data. Never tap the repost counting/removal row. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-notnight-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsActionsUiTest {
    private static final S[] OPTIONS = {S.DOUBLE_TAP_LIKE, S.DOUBLE_TAP_COMMENTS, S.DOUBLE_TAP_NONE};
    private ActivityController<ModSettingsActivity> controller;
    private ModSettingsActivity activity;
    private View decor;
    private SharedPreferences store;

    // Robolectric replaces the application between cases while Prefs retains its process cache.
    private static void detachStore() throws Exception {
        Field field = Prefs.class.getDeclaredField("preferences");
        field.setAccessible(true);
        field.set(null, null);
    }

    @Before public void setup() throws Exception {
        detachStore();
        store = RuntimeEnvironment.getApplication().getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
        assertTrue(store.edit().clear().commit());
        controller = Robolectric.buildActivity(ModSettingsActivity.class);
        activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        controller.setup();
        decor = activity.getWindow().getDecorView();
        settle();
        assertNotNull(label(S.SECTION_PLAYBACK));
        assertNotNull(label(S.ACCOUNT_TOOLS));
        assertFalse(Prefs.restartPending());
    }

    @After public void close() throws Exception {
        if (controller != null) controller.close();
        if (Prefs.loaded()) Prefs.reset();
        detachStore();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(420, TimeUnit.MILLISECONDS);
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

    private TextView label(S key) {
        String text = I18n.get(key);
        return (TextView) find(decor, v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()));
    }

    private View row(S key) {
        View target = label(SettingStyle.title(key));
        assertNotNull("Missing " + key, target);
        while (!target.isClickable() && target.getParent() instanceof View) target = (View) target.getParent();
        assertTrue("No action for " + key, target.isClickable() && target.isEnabled());
        return target;
    }

    private void tap(S key) {
        assertNotSame("Repost scanning must not start", S.REPOST_PURGE, key);
        View target = row(key);
        assertNotSame(S.REPOST_PURGE, target.getTag());
        assertTrue(key.name(), target.performClick());
        settle();
    }

    @SuppressWarnings("deprecation")
    private void back() {
        activity.onBackPressed();
        settle();
        assertFalse(activity.isFinishing());
    }

    private static void checked(View target, boolean expected, String kind) {
        AccessibilityNodeInfo info = target.createAccessibilityNodeInfo();
        assertEquals(kind, info.getClassName().toString());
        assertTrue(info.isCheckable());
        assertEquals(expected, info.isChecked());
    }

    private void capture(String name) throws Exception {
        File dir = new File(System.getProperty("settings.screens", "build/reports/settings-ui"));
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Bitmap frame = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        try {
            decor.draw(new Canvas(frame));
            File output = new File(dir, name + "-api" + Build.VERSION.SDK_INT + ".png");
            try (FileOutputStream stream = new FileOutputStream(output)) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, stream));
            }
        } finally {
            frame.recycle();
        }
    }

    private void current(S label, String action) {
        TextView value = (TextView) find(decor, v -> Prefs.DOUBLE_TAP_ACTION.equals(v.getTag()));
        assertNotNull(value);
        assertEquals(I18n.get(label), value.getText().toString());
        assertEquals(action, Prefs.doubleTapAction());
        assertFalse(Prefs.restartPending());
        assertNull(label(S.RESTART));
        assertFalse(Prefs.switches().containsKey(Prefs.DOUBLE_TAP_ACTION));
        assertFalse(Prefs.switches().containsKey(Prefs.NO_DOUBLE_TAP_LIKE));
    }

    private void options(S selected) {
        for (S key : OPTIONS) {
            View option = find(decor, v -> v.getTag() == key);
            assertNotNull(key.name(), option);
            assertTrue(option.isClickable());
            assertEquals(key == selected, option.isSelected());
            checked(option, key == selected, "android.widget.RadioButton");
            assertEquals(I18n.get(key), option.getContentDescription().toString());
            Rect visible = new Rect();
            assertTrue(key.name(), option.getGlobalVisibleRect(visible));
            assertEquals(key.name(), option.getHeight(), visible.height());
        }
    }

    private void choose(S option, String action) {
        View target = find(decor, v -> v.getTag() == option);
        assertNotNull(option.name(), target);
        assertTrue(target.performClick());
        settle();
        assertNull(find(decor, v -> v.getTag() == option));
        current(option, action);
        assertEquals(action, store.getString(Prefs.DOUBLE_TAP_ACTION, null));
    }

    private void inspectPages(String suffix) throws Exception {
        tap(S.SECTION_PLAYBACK);
        assertNull(label(S.NO_DOUBLE_TAP_LIKE));
        current(S.DOUBLE_TAP_LIKE, "like");
        tap(S.DOUBLE_TAP_ACTION);
        options(S.DOUBLE_TAP_LIKE);
        choose(S.DOUBLE_TAP_COMMENTS, "comments");
        capture("actions-playback-ru" + suffix);
        tap(S.DOUBLE_TAP_ACTION);
        options(S.DOUBLE_TAP_COMMENTS);
        capture("actions-tap-ru" + suffix);
        back();
        current(S.DOUBLE_TAP_COMMENTS, "comments");
        back();
        tap(S.SECTION_PLAYBACK);
        current(S.DOUBLE_TAP_COMMENTS, "comments");
        tap(S.DOUBLE_TAP_ACTION);
        options(S.DOUBLE_TAP_COMMENTS);
        choose(S.DOUBLE_TAP_NONE, "none");
        tap(S.DOUBLE_TAP_ACTION);
        options(S.DOUBLE_TAP_NONE);
        choose(S.DOUBLE_TAP_LIKE, "like");
        back();
        tap(S.ACCOUNT_TOOLS);
        assertNotNull(label(S.COMMENT_REPOSTS));
        assertNotNull(label(S.SELF_REPOST));
        View purge = row(S.REPOST_PURGE);
        assertSame(S.REPOST_PURGE, purge.getTag());
        assertNotNull(label(S.REPOST_PURGE_HINT));
        assertNull(label(S.REPOST_PURGE_COUNTING));
        capture("actions-account-ru" + suffix);
        isolated(S.BLOCK_HOLD_REPOST, Prefs.BLOCK_HOLD_REPOST);
        assertNull(label(S.REPOST_PURGE_COUNTING));
        back();
        tap(S.MORE);
        assertNotNull(label(S.VERSION));
        assertNull(label(S.REPOST_PURGE));
        assertNull(find(decor, v -> v.getTag() == S.REPOST_PURGE));
        assertNull(label(S.REPOST_PURGE_COUNTING));
    }

    @Test public void choicesPersistAndAccountToolsAreSeparateInLightMode() throws Exception {
        inspectPages("");
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-mdpi")
    public void compactDarkSheetShowsAllOptionsAndKeepsTheSameActions() throws Exception {
        inspectPages("-dark");
    }

    private void isolated(S title, String key) {
        Map<String, Boolean> before = Prefs.switches();
        boolean was = Prefs.on(key);
        assertFalse(Prefs.restartPending());
        checked(row(title), was, "android.widget.Switch");
        tap(title);
        checked(row(title), !was, "android.widget.Switch");
        assertEquals(key, !was, store.getBoolean(key, was));
        Map<String, Boolean> expected = new HashMap<>(before);
        expected.put(key, !was);
        assertEquals(key, expected, Prefs.switches());
        assertTrue(key, Prefs.restartPending());
        assertNotNull(label(S.RESTART));
        tap(title);
        checked(row(title), was, "android.widget.Switch");
        assertEquals(key, before, Prefs.switches());
        assertFalse(key, Prefs.restartPending());
    }

    private void details(boolean expand) {
        String action = I18n.get(expand ? S.SHOW_HINTS : S.HIDE_HINTS);
        View button = find(decor, v -> action.contentEquals(v.getContentDescription() == null
                ? "" : v.getContentDescription()));
        assertNotNull(action, button);
        assertTrue(button.performClick());
        settle();
        assertEquals(expand, button.isSelected());
    }

    @Test public void compactFeedExpandsInlineWithoutRecreatingOrTogglingRows() throws Exception {
        tap(S.SECTION_FEED);
        assertNotNull(label(S.FEED_HIDE));
        assertNotNull(label(S.ADS_HINT));
        assertNull(label(S.ADS_DESC));
        Map<String, Boolean> before = Prefs.switches();
        View ads = row(S.ADS);
        assertSame(S.ADS, ads.getTag());
        assertTrue(ads.getContentDescription().toString().contains(I18n.get(S.ADS_DESC)));
        assertFalse(ads.getContentDescription().toString().contains(".. "));
        assertEquals("简介。 重新启动", ModSettingsActivity.spokenSentence("简介。", "重新启动"));
        assertEquals("Пауза. Описание", ModSettingsActivity.spokenSentence("Пауза", "Описание"));
        assertNotNull(label(S.FOR_YOU));
        View shortcut = row(S.FILTER_LANGUAGE);
        assertSame(shortcut.getParent(), row(S.AI_CONTENT).getParent());
        assertTrue(shortcut.getTop() < row(S.AI_CONTENT).getTop());
        capture("enhanced-feed");
        details(true);
        assertSame(ads, row(S.ADS));
        assertNotNull(label(S.ADS_DESC));
        assertNotNull(label(S.HIDE_PHOTOS_DESC));
        assertNull(label(S.ADS_HINT));
        details(false);
        assertNotNull(label(S.ADS_HINT));
        assertNull(label(S.HIDE_PHOTOS_DESC));
        assertEquals(before, Prefs.switches());
        assertFalse(Prefs.restartPending());
    }

    private TextView country(String iso) {
        TextView value = (TextView) find(decor, v -> v instanceof TextView && iso.equals(v.getTag()));
        assertNotNull(iso, value);
        assertEquals(Regions.find(iso).name(I18n.labelLocale()), value.getText().toString());
        assertTrue(value.getCompoundDrawablesRelative()[0] instanceof FlagDot);
        return value;
    }

    @Test public void bothCountryFlagsRemainIndependentOfTheLanguageFilter() throws Exception {
        country("de");
        Prefs.setRegion("fr");
        Prefs.setText(Prefs.FEED_REGION, "by");
        Prefs.set(Prefs.FEED_REGION_OWN, true);
        settle();
        country("fr");
        tap(S.SECTION_REGION);
        country("fr");
        country("by");
        assertNull(label(S.FILTER_LANGUAGE));
        capture("enhanced-countries");
        back();
        tap(S.SECTION_FEED);
        assertNull(label(S.FEED_LANGUAGES));
        checked(row(S.FILTER_LANGUAGE), false, "android.widget.Switch");
        tap(S.FILTER_LANGUAGE);
        assertNotNull(label(S.FEED_LANGUAGES));
        assertEquals("fr", Prefs.region());
        assertEquals("by", Prefs.feedRegion());
        Prefs.setRegion("");
        settle();
        assertNotNull(label(S.FEED_LANGUAGES));
        checked(row(S.FILTER_LANGUAGE), true, "android.widget.Switch");
        assertFalse(Prefs.on(Prefs.AB_LAB));
    }

    private android.widget.ListView languagesList() throws Exception {
        android.widget.ListView list = (android.widget.ListView) find(decor, v -> v instanceof android.widget.ListView);
        assertNotNull(list);
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (list.getCount() < 40 && System.nanoTime() < limit) {
            Thread.sleep(12);
            settle();
        }
        assertTrue("Language index", list.getCount() > 40);
        return list;
    }

    private static void chooseLanguage(android.widget.ListView list, int index, String expected) {
        android.widget.ListAdapter adapter = list.getAdapter();
        if (expected != null) assertEquals(expected, ((LocalizedChoice) adapter.getItem(index)).iso);
        assertTrue(list.performItemClick(adapter.getView(index, null, list), index, index));
        settle();
    }

    @Test public void multiselectSurvivesSearchNavigationAndReturnsToTheAppLanguage() throws Exception {
        Prefs.setText(Prefs.TRANSLATE_EXCLUDE, "de,fr");
        tap(S.SECTION_FEED);
        tap(S.FILTER_LANGUAGE);
        assertEquals("ru", FeedLanguages.active().csv);
        tap(S.FEED_LANGUAGES);
        android.widget.ListView list = languagesList();
        android.widget.EditText query = (android.widget.EditText) find(decor, v -> v instanceof android.widget.EditText);
        assertNotNull(query);
        android.widget.CheckedTextView automatic = (android.widget.CheckedTextView) list.getAdapter().getView(0, null, list);
        assertTrue(automatic.isChecked());
        assertTrue(automatic.getText().toString().contains(I18n.get(S.FEED_LANGUAGE_AUTO)));
        for (String code : new String[]{"pt", "ja", "es"}) {
            query.setText(code);
            settle();
            chooseLanguage(list, 0, code);
        }
        assertEquals("pt,ja,es", Prefs.text(Prefs.FEED_LANGUAGES));
        assertEquals("pt,ja,es", store.getString(Prefs.FEED_LANGUAGES, ""));
        assertEquals("de,fr", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        query.setText("");
        settle();
        assertFalse(((android.widget.CheckedTextView) list.getAdapter().getView(0, null, list)).isChecked());
        back();
        String summary = String.format(I18n.locale(), I18n.get(S.SPEED_SELECTED), 3);
        assertNotNull(find(decor, v -> v instanceof TextView && summary.contentEquals(((TextView) v).getText())));
        capture("language-feed");
        tap(S.FEED_LANGUAGES);
        list = languagesList();
        for (int i = 1; i <= 3; i++)
            assertTrue(((android.widget.CheckedTextView) list.getAdapter().getView(i, null, list)).isChecked());
        capture("language-picker");
        chooseLanguage(list, 0, null);
        assertEquals("", Prefs.text(Prefs.FEED_LANGUAGES));
        assertEquals("ru", FeedLanguages.active().csv);
        assertTrue(((android.widget.CheckedTextView) list.getAdapter().getView(0, null, list)).isChecked());
        back();
        tap(S.FILTER_LANGUAGE);
        assertNull(label(S.FEED_LANGUAGES));
        assertFalse(Prefs.restartPending());
    }

    private View numberChoice(String title) {
        View row = find(decor, item -> item instanceof TextView && title.contentEquals(((TextView) item).getText()));
        assertNotNull(title, row);
        while (!row.isClickable() && row.getParent() instanceof View) row = (View) row.getParent();
        assertTrue(row.isClickable());
        return row;
    }

    @Test public void edgeSpeedPreservesTheSpeedListAndRoundTripsWithTheBackup() throws Exception {
        assertFalse(Prefs.on(Prefs.BIO_LINKS));
        assertTrue(Prefs.on(Prefs.EXTRA_GESTURES));
        String speeds = Prefs.text(Prefs.SPEEDS);
        boolean keep = Prefs.on(Prefs.REMEMBER_SPEED);
        tap(S.SECTION_PLAYBACK);
        tap(S.HOLD_SPEED);
        assertNotNull(label(S.HOLD_SPEED_DESC));
        capture("hold-speed");
        View preset = numberChoice("1,5×");
        checked(preset, false, "android.widget.RadioButton");
        assertTrue(preset.performClick());
        settle();
        assertEquals(150L, Prefs.number(Prefs.HOLD_SPEED));
        assertTrue(Prefs.restartPending());
        assertEquals(speeds, Prefs.text(Prefs.SPEEDS));
        assertEquals(keep, Prefs.on(Prefs.REMEMBER_SPEED));
        assertTrue(store.contains(Prefs.HOLD_SPEED));
        String saved = Prefs.export();
        tap(S.HOLD_SPEED);
        checked(numberChoice("1,5×"), true, "android.widget.RadioButton");
        assertTrue(numberChoice("2× · TikTok").performClick());
        settle();
        assertEquals(0L, Prefs.number(Prefs.HOLD_SPEED));
        assertFalse(Prefs.restartPending());
        SettingsBackup imported = Prefs.reviewBackup(saved);
        assertNotNull(imported);
        assertEquals(1, imported.changes.size());
        assertEquals(150L, imported.changes.get(Prefs.HOLD_SPEED));
        assertNull(Prefs.reviewBackup("{\"module\":\"TiktokPatchXposed\",\"hold_speed\":780}"));
        assertNull(Prefs.reviewBackup("{\"module\":\"TiktokPatchXposed\",\"hold_speed\":1.5}"));
        tap(S.EXTRA_GESTURES);
        assertNull(label(S.HOLD_SPEED));
        assertSame(S.EXTRA_GESTURES, SettingsSearch.prerequisite(S.HOLD_SPEED));
        tap(S.EXTRA_GESTURES);
        assertNotNull(label(S.HOLD_SPEED));
        assertNull(SettingsSearch.prerequisite(S.HOLD_SPEED));
    }

    @Test public void experimentsShortcutOnlyAppearsAfterOptInAndNeverChangesFlags() {
        assertNull(label(S.AB_LAB_TITLE));
        Prefs.set(Prefs.AB_LAB, true);
        settle();
        String before = AbLab.snapshot();
        tap(S.AB_LAB_TITLE);
        assertNotNull(label(S.AB_LAB_TITLE));
        back();
        assertEquals(before, AbLab.snapshot());
        Prefs.set(Prefs.AB_LAB, false);
        settle();
        assertNull(label(S.AB_LAB_TITLE));
        assertNotNull(label(S.SECTION_LAB));
    }

    private void inspectLanguageFilter(String suffix) throws Exception {
        tap(S.SECTION_FEED);
        assertEquals("de", Prefs.region());
        assertNotNull(label(S.FILTER_LANGUAGE_HINT));
        assertNull(label(S.FILTER_LANGUAGE_DESC));
        assertTrue(row(S.FILTER_LANGUAGE).getContentDescription().toString()
                .contains(I18n.get(S.FILTER_LANGUAGE_DESC)));
        details(true);
        assertNotNull(label(S.FILTER_LANGUAGE_DESC));
        details(false);
        checked(row(S.FILTER_LANGUAGE), false, "android.widget.Switch");
        Map<String, Boolean> before = new HashMap<>(Prefs.switches());
        tap(S.FILTER_LANGUAGE);
        checked(row(S.FILTER_LANGUAGE), true, "android.widget.Switch");
        assertTrue(store.getBoolean(Prefs.FILTER_LANGUAGE, false));
        assertEquals("ru", FeedLanguages.active().csv);
        assertFalse(Prefs.restartPending());
        before.put(Prefs.FILTER_LANGUAGE, true);
        assertEquals(before, Prefs.switches());
        capture("language-ru" + suffix);
        back();
        tap(S.SECTION_FEED);
        checked(row(S.FILTER_LANGUAGE), true, "android.widget.Switch");
        Prefs.setRegion("");
        settle();
        assertNotNull(label(S.FEED_LANGUAGES));
        assertEquals("ru", FeedLanguages.active().csv);
        Prefs.setRegion("fr");
        settle();
        assertEquals("ru", FeedLanguages.active().csv);
        tap(S.FILTER_LANGUAGE);
        assertNull(FeedLanguages.active());
        assertNull(label(S.FEED_LANGUAGES));
        assertEquals("fr", Prefs.region());
    }

    @Test public void languageFilterIsIndependentOfSimAndFollowsAppByDefault() throws Exception {
        inspectLanguageFilter("");
    }

    @Test public void draggingTheLanguageFilterCommitsOnceAndSurvivesNavigation() {
        tap(S.SECTION_FEED);
        View target = row(S.FILTER_LANGUAGE);
        View control = find(target, v -> v instanceof Toggle);
        assertNotNull(control);
        int[] changes = {0};
        Runnable count = () -> changes[0]++;
        Prefs.listen(count);
        try {
            SettingsGesture.swipe(decor, control, 1, -36);
            assertEquals(0, changes[0]);
            assertNull(FeedLanguages.active());
            // In a paused render loop the scroller advances only when asked to draw a frame.
            View scroller = target;
            while (!(scroller instanceof android.widget.ScrollView) && scroller.getParent() instanceof View)
                scroller = (View) scroller.getParent();
            assertTrue(scroller instanceof android.widget.ScrollView);
            for (int frame = 0; frame < 60; frame++) {
                shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
                scroller.computeScroll();
            }
            Rect visible = new Rect();
            assertTrue("Switch must be visible after scrolling", control.getGlobalVisibleRect(visible));
            assertEquals("Switch clipped after scrolling", control.getHeight(), visible.height());
            SettingsGesture.swipe(decor, control, 22, 0);
            assertEquals(1, changes[0]);
            assertTrue(store.getBoolean(Prefs.FILTER_LANGUAGE, false));
            assertEquals("ru", FeedLanguages.active().csv);
            checked(target, true, "android.widget.Switch");
            SettingsGesture.swipe(decor, control, 20, 1);
            assertEquals(1, changes[0]);
            back();
            tap(S.SECTION_FEED);
            checked(row(S.FILTER_LANGUAGE), true, "android.widget.Switch");
            SettingsGesture.swipe(decor, label(S.FILTER_LANGUAGE_HINT), 0, 0);
            assertEquals(2, changes[0]);
            assertFalse(store.getBoolean(Prefs.FILTER_LANGUAGE, true));
            assertNull(FeedLanguages.active());
            assertFalse(Prefs.restartPending());
        } finally {
            Prefs.unlisten(count);
        }
    }

    @Test public void powerSaverAppliesSwitchStateWithoutWaitingForAnAnimation() {
        android.os.PowerManager power = activity.getSystemService(android.os.PowerManager.class);
        boolean previous = power.isPowerSaveMode();
        try {
            shadowOf(power).setIsPowerSaveMode(true);
            controller.pause().stop().restart().start().resume();
            settle();
            assertFalse(ModSettingsActivity.motion());
            tap(S.SECTION_FEED);
            View target = row(S.FILTER_LANGUAGE);
            Toggle control = (Toggle) find(target, v -> v instanceof Toggle);
            assertNotNull(control);
            assertTrue(target.performClick());
            checked(target, true, "android.widget.Switch");
            assertTrue(store.getBoolean(Prefs.FILTER_LANGUAGE, false));
            Bitmap frame = Bitmap.createBitmap(control.getWidth(), control.getHeight(), Bitmap.Config.ARGB_8888);
            try {
                control.draw(new Canvas(frame));
                int middle = frame.getHeight() / 2;
                assertEquals(0xFFFFFFFF, frame.getPixel(frame.getWidth() - middle, middle));
                assertEquals(0xFF20D5EC, frame.getPixel(middle, middle));
            } finally { frame.recycle(); }
        } finally {
            shadowOf(power).setIsPowerSaveMode(previous);
            controller.pause().stop().restart().start().resume();
        }
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void languageFilterOnCompactDarkScreens() throws Exception {
        inspectLanguageFilter("-dark");
    }

    private void inspectNavigation(String suffix) throws Exception {
        tap(S.SECTION_INTERFACE);
        S[] names = {S.DIM_TOP_BAR, S.DIM_BOTTOM_BAR, S.HIDE_FRIENDS_TAB, S.HIDE_CREATE_TAB};
        String[] keys = {Prefs.DIM_TOP_BAR, Prefs.DIM_BOTTOM_BAR, Prefs.HIDE_FRIENDS_TAB, Prefs.HIDE_CREATE_TAB};
        assertNotNull(label(S.GROUP_NAVIGATION));
        assertNotNull(label(S.NEW_PROFILE_DESC));
        assertFalse(Prefs.on(Prefs.NEW_PROFILE));
        for (int i = 0; i < keys.length; i++) {
            checked(row(names[i]), false, "android.widget.Switch");
            Map<String, Boolean> expected = new HashMap<>(Prefs.switches());
            expected.put(keys[i], true);
            tap(names[i]);
            checked(row(names[i]), true, "android.widget.Switch");
            assertEquals(expected, Prefs.switches());
            assertTrue(store.getBoolean(keys[i], false));
            assertFalse(Prefs.restartPending());
            if (i == 1 || i == 2) tap(names[i]);
        }
        TextView heading = label(S.GROUP_NAVIGATION);
        View parent = heading;
        while (!(parent instanceof android.widget.ScrollView) && parent.getParent() instanceof View) {
            parent = (View) parent.getParent();
        }
        assertTrue(parent instanceof android.widget.ScrollView);
        Rect start = new Rect();
        heading.getDrawingRect(start);
        ((android.widget.ScrollView) parent).offsetDescendantRectToMyCoords(heading, start);
        parent.scrollTo(0, start.top - parent.getPaddingTop() + Math.round(6 * activity.getResources().getDisplayMetrics().density));
        settle();
        capture("navigation-ru" + suffix);
        back();
        tap(S.SECTION_INTERFACE);
        for (int i = 0; i < names.length; i++) checked(row(names[i]), i == 0 || i == 3, "android.widget.Switch");
        isolated(S.NEW_PROFILE, Prefs.NEW_PROFILE);
    }

    @Test public void navigationChangesWithoutRestartInLightMode() throws Exception {
        inspectNavigation("");
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void navigationRemainsIndependentOnCompactDarkScreens() throws Exception {
        inspectNavigation("-dark");
    }

    @Test public void theSeparateTripleSpeedSwitchKeepsTheCustomSpeedList() {
        Prefs.setText(Prefs.SPEEDS, "0.5 1 1.5 2");
        tap(S.SECTION_PLAYBACK);
        assertNotNull(label(S.SPEEDS));
        isolated(S.SPEED_3X, Prefs.SPEED_3X);
        assertEquals("0.5 1 1.5 2", Prefs.text(Prefs.SPEEDS));
        assertEquals("0.5 1 1.5 2", store.getString(Prefs.SPEEDS, null));
    }

    @Test public void allEightFormerExtrasHaveIndependentRowsInTheirOwnSections() {
        assertFalse(Prefs.switches().containsKey(Prefs.EXTRA_FEATURES));
        assertEquals(8, Prefs.EXTRA_GROUPS.length);
        tap(S.SECTION_PLAYBACK);
        isolated(S.EXTRA_GESTURES, Prefs.EXTRA_GESTURES);
        isolated(S.EXTRA_AUTO_SCROLL, Prefs.EXTRA_AUTO_SCROLL);
        isolated(S.EXTRA_BACKGROUND_PLAY, Prefs.EXTRA_BACKGROUND_PLAY);
        isolated(S.EXTRA_FEED_DATE, Prefs.EXTRA_FEED_DATE);
        back();
        tap(S.SECTION_INTERFACE);
        isolated(S.EXTRA_CHAT_ARCHIVE, Prefs.EXTRA_CHAT_ARCHIVE);
        back();
        tap(S.SECTION_SOCIAL);
        isolated(S.EXTRA_FAVORITES, Prefs.EXTRA_FAVORITES);
        isolated(S.EXTRA_COMMENT_MEDIA, Prefs.EXTRA_COMMENT_MEDIA);
        isolated(S.EXTRA_COMMENT_TOOLS, Prefs.EXTRA_COMMENT_TOOLS);
        assertNull(label(S.SELF_REPOST));
        assertNull(label(S.COMMENT_REPOSTS));
    }
}
