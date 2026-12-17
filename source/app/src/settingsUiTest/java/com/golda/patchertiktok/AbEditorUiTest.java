package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class AbEditorUiTest {
    private ActivityController<ModSettingsActivity> lifecycle;
    private ModSettingsActivity activity;
    private View decor;
    private Palette palette;
    private static final String DEMO = "qa_only_menu_label";
    private static final String NEEDLE = "SampleCaption427";

    @Before public void setup() throws Exception {
        AbLab.resetForTest();
        lifecycle = Robolectric.buildActivity(ModSettingsActivity.class);
        activity = lifecycle.get();
        activity.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        lifecycle.setup();
        palette = Palette.preview(false, false, 0);
        decor = activity.getWindow().getDecorView();
        settle();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> defaults() throws Exception {
        Field values = AbOverrides.class.getDeclaredField("VALUES");
        values.setAccessible(true);
        return (Map<String, Object>) values.get(null);
    }

    @After public void close() throws Exception {
        defaults().remove(DEMO);
        Prefs.set(Prefs.AB_LAB, false);
        if (lifecycle != null) lifecycle.close();
        AbLab.resetForTest();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
    }

    private void await(BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            settle();
            if (done.getAsBoolean()) return;
            Thread.sleep(12);
        } while (System.nanoTime() < end);
        fail("Timed out waiting for the experiment list");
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
        return find(decor, v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()));
    }

    private void tap(S key) {
        View target = label(I18n.get(key));
        assertNotNull(key.name(), target);
        while (!target.isClickable() && target.getParent() instanceof View) target = (View) target.getParent();
        assertTrue(key.name(), target.performClick());
        settle();
    }

    private AbLabForm form(String text) {
        return AbLabForm.of(activity, palette, text);
    }

    private View item(String key) {
        return find(decor, v -> key.equals(v.getTag()) && v.isClickable());
    }

    @Test public void searchInValuesIncludesModuleDefaultsAndDoesNotMutateThem() throws Exception {
        defaults().put(DEMO, NEEDLE);
        Prefs.set(Prefs.AB_LAB, true);
        tap(S.SECTION_LAB);
        tap(S.AB_LAB_OPEN);
        await(() -> label(I18n.get(S.AB_LAB_LOADING)) == null);
        EditText search = (EditText) find(decor, v -> v instanceof EditText);
        assertNotNull(search);
        search.setText("qa_only");
        search.setText("caption");
        search.setText(NEEDLE);
        await(() -> label(I18n.get(S.NOTHING_FOUND)) != null);
        assertNull(item(DEMO));
        tap(S.AB_LAB_SEARCH_VALUES);
        await(() -> item(DEMO) != null);
        assertNotNull(item(DEMO));
        tap(S.AB_LAB_FILTER_CUSTOM);
        await(() -> item(DEMO) == null);
        View filters = find(decor, v -> I18n.get(S.AB_LAB_FILTERS).equals(v.getContentDescription()));
        assertNotNull(filters);
        assertTrue(filters.performClick());
        settle();
        tap(S.AB_LAB_FILTER_MOD);
        await(() -> item(DEMO) != null);
        search.setText("this-page-will-close");
        activity.onBackPressed();
        settle();
        assertNotNull(label(I18n.get(S.AB_LAB_OPEN)));
        assertEquals(NEEDLE, defaults().get(DEMO));
        assertNull(AbLab.rawOverride(DEMO));
    }

    @Test public void editorStartsWithTheDisplayedModuleValueWithoutSavingIt() throws Exception {
        defaults().put(DEMO, NEEDLE);
        Prefs.set(Prefs.AB_LAB, true);
        tap(S.SECTION_LAB);
        tap(S.AB_LAB_OPEN);
        View filters = find(decor, v -> I18n.get(S.AB_LAB_FILTERS).equals(v.getContentDescription()));
        assertNotNull(filters);
        assertTrue(filters.performClick());
        settle();
        tap(S.AB_LAB_FILTER_MOD);
        await(() -> item(DEMO) != null);
        View target = item(DEMO);
        while (!target.isClickable() && target.getParent() instanceof View) target = (View) target.getParent();
        assertTrue(target.performClick());
        settle();
        View field = find(decor, v -> v instanceof EditText && NEEDLE.contentEquals(((EditText) v).getText()));
        assertNotNull("The row shows the value but the editor is blank", field);
        activity.onBackPressed();
        settle();
        assertEquals(NEEDLE, defaults().get(DEMO));
        assertNull(AbLab.rawOverride(DEMO));
    }

    @Test public void resetShowsTheModuleDefaultIfItDiffersFromTikTok() throws Exception {
        Method sheet = ModSettingsActivity.class.getDeclaredMethod("abBoolSheet", String.class, String.class,
                String.class, String.class, String.class, String.class, Runnable.class);
        sheet.setAccessible(true);
        View content = (View) sheet.invoke(activity, DEMO, "Test", "Z:false", "Z:false", "I:1", "Z:false",
                (Runnable) () -> { });
        String expected = I18n.get(S.AB_LAB_MOD_BADGE) + " · " + I18n.get(S.AB_STATE_ON);
        assertNotNull(find(content, v -> v instanceof TextView && I18n.get(S.AB_AUTO).contentEquals(((TextView) v).getText())));
        assertNotNull(find(content, v -> v instanceof TextView && expected.contentEquals(((TextView) v).getText())));
        assertNull(find(content, v -> v instanceof TextView && I18n.get(S.AB_LAB_DEFAULT).contentEquals(((TextView) v).getText())));
        assertNull(AbLab.rawOverride(DEMO));
    }

    @Test public void disclosureShowsCompleteSelectableSourcesWithoutChangingTheDraft() throws Exception {
        String original = "Original first line\n01234567890123456789012345678901234567890123456789 — end";
        String module = "Module first line\n01234567890123456789012345678901234567890123456789 — last";
        Method sheet = ModSettingsActivity.class.getDeclaredMethod("abValueSheet", String.class, String.class,
                char.class, String.class, String.class, String.class, String.class, Runnable.class);
        sheet.setAccessible(true);
        View content = (View) sheet.invoke(activity, DEMO, "Test", 'S', "S:" + original,
                null, "S:" + module, "S:draft", (Runnable) () -> fail("Must not save"));
        TextView reveal = (TextView) find(content, v -> v instanceof TextView
                && I18n.get(S.AB_LAB_DETAILS).contentEquals(((TextView) v).getText()));
        assertNotNull(reveal);
        android.graphics.drawable.Drawable chevron = reveal.getCompoundDrawablesRelative()[2];
        assertNotNull(chevron);
        Predicate<View> source = v -> v instanceof TextView
                && ((TextView) v).getText().toString().contains(original);
        assertNull(find(content, source));
        assertTrue(reveal.performClick());
        assertNotSame(chevron, reveal.getCompoundDrawablesRelative()[2]);
        TextView details = (TextView) find(content, source);
        assertNotNull(details);
        assertTrue(details.getText().toString().contains(module));
        assertTrue(details.isTextSelectable());
        assertTrue(reveal.performClick());
        assertSame(chevron, reveal.getCompoundDrawablesRelative()[2]);
        assertNull(find(content, source));
        assertEquals("draft", ((EditText) find(content, v -> v instanceof EditText)).getText().toString());
        assertNull(AbLab.rawOverride(DEMO));
    }

    @Test public void editingAnotherFieldKeepsMixedAndCommaContainingArraysIntact() throws Exception {
        AbLabForm form = form("{\"x\":[1,\"02\",true],\"y\":[\"a,b\",\"\",\" a \"]}");
        assertNotNull(form);
        String json = form.toJson(new StringBuilder());
        assertNotNull(json);
        JSONObject result = new JSONObject(json);
        JSONArray x = result.getJSONArray("x");
        assertEquals(1, x.get(0));
        assertEquals("02", x.get(1));
        assertEquals(Boolean.TRUE, x.get(2));
        JSONArray y = result.getJSONArray("y");
        assertEquals(3, y.length());
        assertEquals("a,b", y.get(0));
        assertEquals("", y.get(1));
        assertEquals(" a ", y.get(2));
    }

    @Test public void rejectTrailingJsonAndOverflowInsteadOfSavingAPartialValue() throws Exception {
        assertNull(AbLab.validateValue('O', "{\"ok\":true} \n"));
        assertNotNull(AbLab.validateValue('O', "{\"ok\":true} garbage"));
        assertNull(form("{\"ok\":true} {}"));
        assertNotNull(AbLab.validateValue('O', "invalid_text"));
        assertNotNull(AbLab.validateValue('O', "{\"label\":unquoted}"));
        assertNull(AbLab.validateValue('O', "[true, 0, null, \"abc\"]"));
        assertNull(AbLab.validateValue('O', "null"));
        assertNotNull(AbLab.validateValue('F', "1e90"));
        assertNotNull(AbLab.validateValue('D', "1e600"));
        assertNotNull(AbLab.validateValue('D', "NaN"));
        assertNull(AbLab.validateValue('D', "0.375"));
    }

    @Test public void invalidBackupCannotReplaceSavedFlagsOrOtherSettings() throws Exception {
        Prefs.set(Prefs.AB_LAB, true);
        AbLab.set(DEMO, 'S', NEEDLE);
        JSONObject flags = new JSONObject().put("other", "O:{\"title\":bad}");
        JSONObject file = new JSONObject().put("module", "TiktokPatchXposed")
                .put(Prefs.VIDEO_INFO, true).put(SettingsBackup.OVERRIDES, flags);
        assertNull(Prefs.reviewBackup(file.toString()));
        assertFalse(AbLab.importOverrides(flags));
        assertEquals("S:" + NEEDLE, AbLab.rawOverride(DEMO));
        assertNull(AbLab.rawOverride("other"));
        flags.put("other", "O:{\"title\":\"valid\"}");
        assertNotNull(Prefs.reviewBackup(file.toString()));
        assertEquals("S:" + NEEDLE, AbLab.rawOverride(DEMO));
    }

    @Test public void invalidBooleanListCannotSilentlyBecomeFalse() {
        AbLabForm form = form("{\"display\":[true,false]}");
        assertNotNull(form);
        EditText input = (EditText) find(form.view, v -> v instanceof EditText);
        assertNotNull(input);
        input.setText("true, bad");
        assertNull(form.toJson(new StringBuilder()));
    }

    @Test public void badNumberKeepsTheDraftWhenSwitchingToJson() throws Exception {
        Method sheet = ModSettingsActivity.class.getDeclaredMethod("abValueSheet", String.class, String.class,
                char.class, String.class, String.class, String.class, String.class, Runnable.class);
        sheet.setAccessible(true);
        View content = (View) sheet.invoke(activity, DEMO, "Test", 'O', "O:{\"width\":12}", null, null, null, (Runnable) () -> { });
        EditText input = (EditText) find(content, v -> v instanceof EditText);
        assertNotNull(input);
        input.setText("");
        View json = find(content, v -> v instanceof TextView && I18n.get(S.AB_LAB_RAW_JSON).contentEquals(((TextView) v).getText()));
        assertNotNull(json);
        assertTrue(json.performClick());
        settle();
        assertSame(input, find(content, v -> v instanceof EditText));
        assertEquals("", input.getText().toString());
        assertNull(AbLab.rawOverride(DEMO));
    }
}
