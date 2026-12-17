package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.EditText;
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
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Exercise the actual settings activity with local, synthetic data and no TikTok process. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsScreensUiTest {
    private ActivityController<ModSettingsActivity> controller;
    private ModSettingsActivity activity;
    private View decor;

    @Before public void open() throws Exception {
        // Each Robolectric case owns a new Application and its startup snapshot.
        java.lang.reflect.Field store = Prefs.class.getDeclaredField("preferences");
        store.setAccessible(true);
        store.set(null, null);
        assertTrue(org.robolectric.RuntimeEnvironment.getApplication()
                .getSharedPreferences(Prefs.FILE, android.content.Context.MODE_PRIVATE)
                .edit().clear().commit());
        controller = Robolectric.buildActivity(ModSettingsActivity.class);
        activity = controller.get();
        // TikTok supplies its own toolbar. Match its no-action-bar host theme.
        activity.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        controller.setup();
        decor = activity.getWindow().getDecorView();
        settle();
    }

    @After public void close() {
        if (controller != null) controller.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(360, TimeUnit.MILLISECONDS);
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        do {
            settle();
            if (done.getAsBoolean()) return;
            Thread.sleep(15);
        } while (System.nanoTime() < end);
        fail("Android UI did not reach expected state");
    }

    private static View find(View view, Predicate<View> match) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (match.test(view)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = find(group.getChildAt(i), match);
                if (found != null) return found;
            }
        }
        return null;
    }

    private View label(String text) {
        return find(decor, v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()));
    }

    private void click(S key) {
        String text = I18n.get(key);
        View row = label(text);
        assertNotNull("Missing " + key + " / " + text, row);
        while (!row.isClickable() && row.getParent() instanceof View) row = (View) row.getParent();
        assertTrue("Cannot tap " + key, row.performClick());
        settle();
    }

    private EditText input() {
        EditText field = (EditText) find(decor, v -> v instanceof EditText);
        assertNotNull("No edit field", field);
        return field;
    }

    private ListView list() {
        ListView list = (ListView) find(decor, v -> v instanceof ListView);
        assertNotNull("No list", list);
        return list;
    }

    private void back() {
        activity.onBackPressed();
        settle();
    }

    private void capture(String name) throws Exception {
        String path = System.getProperty("settings.screens");
        if (path == null || path.isEmpty()) return;
        File dir = new File(path);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Bitmap frame = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(frame));
        try (FileOutputStream stream = new FileOutputStream(new File(dir, name + "-api" + android.os.Build.VERSION.SDK_INT + ".png"))) {
            assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            frame.recycle();
        }
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-mdpi")
    public void compactIconsStayCenteredAndCloseDoesNotChangeTheSelection() throws Exception {
        capture("home-compact-ru");
        Prefs.setText(Prefs.SPEEDS, "1 1.5 2");
        click(S.SECTION_PLAYBACK);
        click(S.SPEEDS);
        View target = find(decor, v -> I18n.get(S.CLOSE_PANEL).contentEquals(
                v.getContentDescription() == null ? "" : v.getContentDescription()));
        assertTrue(target instanceof android.widget.ImageView);
        android.widget.ImageView close = (android.widget.ImageView) target;
        float density = close.getResources().getDisplayMetrics().density;
        assertTrue(close.getWidth() >= 48 * density && close.getHeight() >= 48 * density);
        assertEquals(android.widget.ImageView.ScaleType.CENTER, close.getScaleType());
        assertEquals(Math.round(24 * density), close.getDrawable().getBounds().width());
        assertEquals(Math.round(24 * density), close.getDrawable().getBounds().height());
        android.graphics.Rect last = new android.graphics.Rect();
        View three = label("3×");
        assertNotNull(three);
        assertTrue(three.getGlobalVisibleRect(last));
        assertEquals(three.getHeight(), last.height());
        capture("speeds-mdpi-ru");
        assertTrue(close.performClick());
        settle();
        assertNull(find(decor, v -> v instanceof SpeedSheet));
        assertEquals("1 1.5 2", Prefs.text(Prefs.SPEEDS));
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void largeTextKeepsBothSpeedActionsReachable() throws Exception {
        controller.close();
        controller = null;
        org.robolectric.RuntimeEnvironment.setFontScale(1.5f);
        try {
            open();
            Prefs.setText(Prefs.SPEEDS, "1 2");
            click(S.SECTION_PLAYBACK);
            click(S.SPEEDS);
            capture("speeds-large-ru");
            View lastSpeed = label("3×");
            assertNotNull(lastSpeed);
            android.graphics.Rect lastBounds = new android.graphics.Rect();
            assertTrue(lastSpeed.getGlobalVisibleRect(lastBounds));
            assertEquals(lastSpeed.getHeight(), lastBounds.height());
            assertEquals(1, ((TextView) label(I18n.get(S.SECTION_PLAYBACK))).getLineCount());
            for (S key : new S[]{S.SPEED_ADD, S.SPEED_RESET}) {
                TextView action = (TextView) label(I18n.get(key));
                assertNotNull(action);
                android.graphics.Rect visible = new android.graphics.Rect();
                assertTrue(action.getGlobalVisibleRect(visible));
                assertEquals(action.getHeight(), visible.height());
                assertEquals(1, action.getLineCount());
                assertTrue(action.getHeight() >= action.getLayout().getHeight()
                        + action.getPaddingTop() + action.getPaddingBottom());
            }
            click(S.SPEED_ADD);
            input().setText("1,7");
            click(S.SPEED_CONFIRM);
            assertEquals("1 1.7 2", Prefs.text(Prefs.SPEEDS));
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(1f);
        }
    }

    @Test public void lowRamReopensLanguagePickerWithoutRetainingTheIndex() throws Exception {
        android.app.ActivityManager manager = activity.getSystemService(android.app.ActivityManager.class);
        shadowOf(manager).setIsLowRamDevice(true);
        try {
            controller.recreate();
            activity = controller.get();
            decor = activity.getWindow().getDecorView();
            settle();
            assertTrue(activity.getSystemService(android.app.ActivityManager.class).isLowRamDevice());
            Prefs.set(Prefs.AUTO_TRANSLATE, true);
            Prefs.setText(Prefs.TRANSLATE_EXCLUDE, "ru, pt-BR");
            click(S.SECTION_SOCIAL);
            java.lang.reflect.Field cache = ModSettingsActivity.class.getDeclaredField("languageIndex");
            cache.setAccessible(true);
            for (int pass = 0; pass < 2; pass++) {
                click(S.TRANSLATE_EXCLUDE);
                ListView rows = list();
                await(() -> rows.getCount() > 150 && rows.getChildCount() > 1);
                assertNull(cache.get(activity));
                assertTrue(rows.getChildCount() < 30);
                input().setText("Deutsch");
                settle();
                assertEquals(1, rows.getCount());
                back();
                assertEquals("ru, pt-BR", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
            }
        } finally {
            shadowOf(manager).setIsLowRamDevice(false);
        }
    }

    @Test public void opensHome() throws Exception {
        assertEquals("Настройки мода", I18n.get(S.MOD_SETTINGS));
        assertNotNull(label(I18n.get(S.MOD_SETTINGS)));
        assertNotNull(label(I18n.get(S.SECTION_FEED)));
        assertNotNull(label(I18n.get(S.MORE)));
        capture("home-ru");
    }

    @Test public void playbackScreenOpensWithoutChangingSettings() throws Exception {
        String before = Prefs.export();
        click(S.SECTION_PLAYBACK);
        assertNotNull(label(I18n.get(S.REMEMBER_SPEED)));
        capture("playback-ru");
        back();
        assertEquals(before, Prefs.export());
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void compactPlaybackLabelsStayReadable() throws Exception {
        S title = S.REMEMBER_SPEED;
        S description = S.SPEED_HINT;
        input().setText(I18n.get(title));
        settle();
        ListView results = list();
        View result = label(I18n.get(title));
        int index = results.getPositionForView(result);
        assertTrue(index >= 0);
        assertTrue(results.performItemClick(result, index, index));
        settle();
        TextView caption = (TextView) label(I18n.get(description));
        assertNotNull(caption);
        assertNotNull(caption.getLayout());
        for (int line = 0; line < caption.getLineCount(); line++) {
            assertEquals(0, caption.getLayout().getEllipsisCount(line));
        }
        android.graphics.Rect visible = new android.graphics.Rect();
        assertTrue(caption.getGlobalVisibleRect(visible));
        assertEquals(caption.getHeight(), visible.height());
        assertTrue(label(I18n.get(title)).getGlobalVisibleRect(visible));
        capture("playback-compact-ru");
    }

    @Test public void speedsAreOneTapChoicesAndCustomInputIsSeparate() throws Exception {
        Prefs.setText(Prefs.SPEEDS, "0.5 1 1.5 2");
        click(S.SECTION_PLAYBACK);
        click(S.SPEEDS);
        ListView speeds = list();
        assertNotNull(label(I18n.get(S.SPEED_ADD)));
        assertNull(find(decor, v -> v instanceof EditText && v.hasFocus()));
        View option = label("0,75×");
        assertNotNull(option);
        int index = speeds.getPositionForView(option);
        assertTrue(index >= 0);
        speeds.performItemClick(option, index, index);
        settle();
        assertEquals("0.5 0.75 1 1.5 2", Prefs.text(Prefs.SPEEDS));
        assertTrue(((CheckedTextView) label("0,75×")).isChecked());
        capture("speeds-ru");
        click(S.SPEED_ADD);
        input().setText("1,5");
        settle();
        assertNotNull(label(I18n.get(S.SPEED_DUPLICATE)));
        assertFalse(label(I18n.get(S.SPEED_CONFIRM)).isEnabled());
        input().setText("1,65");
        settle();
        capture("speed-add-ru");
        click(S.SPEED_CONFIRM);
        assertEquals("0.5 0.75 1 1.5 1.65 2", Prefs.text(Prefs.SPEEDS));
        assertNotNull(label("1,65×"));
        back();
        click(S.SPEEDS);
        assertNotNull(label("1,65×"));
        click(S.SPEED_RESET);
        assertEquals("", Prefs.text(Prefs.SPEEDS));
        back();
        assertNotNull(label(I18n.get(S.SPEEDS_TIKTOK)));
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void compactSpeedSheetKeepsTheActionsVisible() throws Exception {
        Prefs.setText(Prefs.SPEEDS, "1,2");
        click(S.SECTION_PLAYBACK);
        click(S.SPEEDS);
        assertTrue(label(I18n.get(S.SPEED_ADD)).getGlobalVisibleRect(new android.graphics.Rect()));
        assertTrue(label(I18n.get(S.SPEED_RESET)).getGlobalVisibleRect(new android.graphics.Rect()));
        capture("speeds-small-ru");
        click(S.SPEED_ADD);
        input().setText("1,2");
        click(S.SPEED_CONFIRM);
        assertEquals("1 1.2 2", Prefs.text(Prefs.SPEEDS));
    }

    @Test public void aManualLanguageEditIsSavedOnPause() {
        Prefs.set(Prefs.AUTO_TRANSLATE, true);
        Prefs.setText(Prefs.TRANSLATE_EXCLUDE, "ru");
        click(S.SECTION_SOCIAL);
        click(S.TRANSLATE_EXCLUDE);
        ListView rows = list();
        rows.performItemClick(rows.getChildAt(0), 0, 0);
        settle();
        input().setText("ru, fr");
        assertEquals("ru", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        controller.pause();
        assertEquals("ru, fr", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        controller.resume();
    }

    @Test public void languageSearchPreservesTagsAndManualEdits() throws Exception {
        Prefs.set(Prefs.AUTO_TRANSLATE, true);
        Prefs.setText(Prefs.TRANSLATE_EXCLUDE, "ru, pt-BR, xx");
        click(S.SECTION_SOCIAL);
        click(S.TRANSLATE_EXCLUDE);
        ListView list = list();
        await(() -> list.getCount() > 150 && list.getChildCount() > 1);
        assertTrue(list.getChildCount() < 30);
        assertTrue(((CheckedTextView) list.getChildAt(1)).isChecked());
        capture("languages-ru");
        input().setText("Deutsch");
        settle();
        assertEquals(1, list.getCount());
        assertEquals("Немецкий", ((TextView) list.getChildAt(0)).getText().toString());
        list.performItemClick(list.getChildAt(0), 0, 0);
        settle();
        assertTrue(((CheckedTextView) list.getChildAt(0)).isChecked());
        assertEquals("ru, pt-BR, xx, de", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        input().setText("pt");
        settle();
        list.performItemClick(list.getChildAt(0), 0, 0);
        settle();
        assertEquals("ru, xx, de", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        input().setText("");
        settle();
        list.performItemClick(list.getChildAt(0), 0, 0);
        settle();
        input().setText("en-US, ru");
        back();
        assertEquals("en-US, ru", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
        input().setText("en");
        settle();
        assertTrue(((CheckedTextView) list.getChildAt(0)).isChecked());
        back();
        assertNotNull(label(I18n.get(S.TRANSLATE_EXCLUDE)));
    }

    @Test public void reviewCancelThenApplyBackup() throws Exception {
        Prefs.set(Prefs.HIDE_PHOTOS, false);
        Prefs.set(Prefs.AUTO_TRANSLATE, true);
        String data = "{\"module\":\"TiktokPatchXposed\",\"version\":1,\"hide_photo_posts\":true,"
                + "\"auto_translate_comments\":false,\"filter_words\":\"synthetic-private-rule\"}";
        activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("sample", data));
        click(S.MORE);
        click(S.BACKUP_IMPORT);
        assertEquals(0, input().length());
        click(S.BACKUP_PASTE);
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        assertFalse(Prefs.on(Prefs.HIDE_PHOTOS));
        assertNotNull(label(I18n.get(S.BACKUP_ENABLE)));
        assertNotNull(label(I18n.get(S.BACKUP_DISABLE)));
        assertNull(label("synthetic-private-rule"));
        capture("import-ru");
        back();
        assertFalse(Prefs.on(Prefs.HIDE_PHOTOS));
        input().setText(data);
        click(S.BACKUP_REVIEW);
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        click(S.BACKUP_APPLY);
        await(() -> Prefs.on(Prefs.HIDE_PHOTOS) && label(I18n.get(S.BACKUP_EXPORT)) != null);
        assertEquals("synthetic-private-rule", Prefs.text(Prefs.FILTER_WORDS));
        await(() -> label(I18n.get(S.BACKUP_UNDO)) != null);
        assertFalse(Prefs.on(Prefs.AUTO_TRANSLATE));
        Prefs.setText(Prefs.FILTER_WORDS, "new-private-rule");
        click(S.BACKUP_UNDO);
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        assertNotNull(label(I18n.get(S.BACKUP_UNDO_HINT)));
        assertNull(label("new-private-rule"));
        assertNull(label("synthetic-private-rule"));
        capture("undo-import-ru");
        back();
        assertTrue(Prefs.on(Prefs.HIDE_PHOTOS));
        click(S.BACKUP_UNDO);
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        click(S.BACKUP_APPLY);
        await(() -> !Prefs.on(Prefs.HIDE_PHOTOS) && label(I18n.get(S.BACKUP_UNDO)) == null);
        assertTrue(Prefs.on(Prefs.AUTO_TRANSLATE));
        assertEquals("new-private-rule", Prefs.text(Prefs.FILTER_WORDS));
    }

    @Test public void searchExplainsPrerequisiteAndPreservesQueryWithoutEnablingIt() throws Exception {
        Prefs.set(Prefs.OLD_VIDEOS, false);
        input().setText("возраст видео");
        settle();
        ListView results = list();
        String expected = I18n.get(S.OLD_AGE) + "\n" + SettingsSearch.prerequisiteHint(S.OLD_VIDEOS);
        View hit = label(expected);
        assertNotNull("Missing explanation", hit);
        capture("search-ru");
        int position = results.getPositionForView(hit);
        assertTrue(position >= 0);
        results.performItemClick(hit, position, position);
        settle();
        assertNotNull(label(I18n.get(S.OLD_VIDEOS)));
        assertNull(label(I18n.get(S.OLD_AGE)));
        assertFalse(Prefs.on(Prefs.OLD_VIDEOS));
        back();
        assertEquals("возраст видео", input().getText().toString());
        assertNotNull(label(expected));
        back();
        assertEquals("", input().getText().toString());
    }

    @Test public void countrySearchReusesRowsAndDoesNotChangeTheRegionOnBack() throws Exception {
        Prefs.setRegion("de");
        click(S.SECTION_REGION);
        View region = find(decor, v -> v.getTag() == S.REGION && v.isClickable());
        assertNotNull(region);
        region.performClick();
        settle();
        ListView rows = list();
        await(() -> rows.getCount() > 150 && rows.getChildCount() > 1);
          CheckedTextView current = (CheckedTextView) rows.getChildAt(1);
          assertEquals("Германия", current.getText().toString());
          assertTrue(current.isChecked());
          assertTrue(current.getCompoundDrawablesRelative()[0] instanceof FlagDot);
        assertTrue(rows.getChildCount() < 30);
        input().setText("France");
        settle();
        assertEquals("Франция", ((TextView) rows.getChildAt(0)).getText().toString());
        back();
        assertEquals("de", Prefs.region());
    }

    @Test @Config(qualifiers = "ar-rEG-w320dp-h640dp-night-xhdpi")
    public void arabicLanguageListUsesRtlAndEmptyRowsCannotBeTapped() throws Exception {
        assertEquals("ar", I18n.locale().getLanguage());
        Prefs.set(Prefs.AUTO_TRANSLATE, true);
        Prefs.setText(Prefs.TRANSLATE_EXCLUDE, "ar, uk");
        click(S.SECTION_SOCIAL);
        click(S.TRANSLATE_EXCLUDE);
        ListView rows = list();
        await(() -> rows.getCount() > 150 && rows.getChildCount() > 1);
        assertEquals(View.LAYOUT_DIRECTION_RTL, rows.getLayoutDirection());
        capture("languages-ar");
        input().setText("zzzzzzzz");
        settle();
        assertEquals(1, rows.getCount());
        assertFalse(rows.getAdapter().isEnabled(0));
        rows.performItemClick(rows.getChildAt(0), 0, 0);
        assertEquals("ar, uk", Prefs.text(Prefs.TRANSLATE_EXCLUDE));
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void darkSmallScreenShowsBothActionsAndAllowsCancellingALargeBackup() throws Exception {
        click(S.MORE);
        click(S.BACKUP_IMPORT);
        org.json.JSONObject copy = new org.json.JSONObject(Prefs.export());
        for (String key : Prefs.switches().keySet()) copy.put(key, !Prefs.on(key));
        boolean before = Prefs.on(Prefs.AUTO_STREAK);
        input().setText(copy.toString());
        click(S.BACKUP_REVIEW);
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        View cancel = label(activity.getString(android.R.string.cancel));
        assertNotNull(cancel);
        assertTrue(cancel.getGlobalVisibleRect(new android.graphics.Rect()));
        assertTrue(label(I18n.get(S.BACKUP_APPLY)).getGlobalVisibleRect(new android.graphics.Rect()));
        capture("import-small-ru");
        back();
        assertEquals(before, Prefs.on(Prefs.AUTO_STREAK));
    }
}
