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
        if (!"preview".equals(BuildConfig.BUILD_TYPE)) {
            tap(S.MODE_ALL);
            assertFalse(Prefs.on(Prefs.SETTINGS_SIMPLE));
            assertTrue(label(S.MODE_ALL).isSelected());
        }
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
        View target = label(key);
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
        File dir = new File(System.getProperty("preview.screens", "build/reports/settings-ui"));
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
