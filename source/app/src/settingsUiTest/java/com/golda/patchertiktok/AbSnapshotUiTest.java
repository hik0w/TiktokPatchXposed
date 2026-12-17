package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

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

import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Full snapshots replace overrides. Legacy partial backups leave them untouched. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class AbSnapshotUiTest {
    private static final String KEY = "qa_only_ab_snapshot";
    private static final String OTHER = "live:qa_only_other";
    private static final String VALUE = "qa sample value";
    private ActivityController<ModSettingsActivity> controller;
    private ModSettingsActivity activity;
    private SharedPreferences saved;
    private View decor;
    private boolean originalPhotos;

    @Before public void open() {
        AbLab.resetForTest();
        controller = Robolectric.buildActivity(ModSettingsActivity.class);
        activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        controller.setup();
        saved = activity.getSharedPreferences(AbLab.FILE, Context.MODE_PRIVATE);
        decor = activity.getWindow().getDecorView();
        originalPhotos = Prefs.on(Prefs.HIDE_PHOTOS);
        AbLab.clearAll();
        settle();
    }

    @After public void close() {
        if (controller != null) controller.close();
        Prefs.set(Prefs.HIDE_PHOTOS, originalPhotos);
        if (saved != null) saved.edit().clear().commit();
        AbLab.resetForTest();
    }

    @Test public void emptySnapshotWarnsAndOnlyResetsAfterExplicitConfirmation() throws Exception {
        String empty = Prefs.export();
        assertEquals(0, new JSONObject(empty).getJSONObject(SettingsBackup.OVERRIDES).length());
        AbLab.set(KEY, 'S', VALUE);
        AbLab.set(OTHER, 'Z', "false");
        assertOriginalValues();
        review(empty);
        assertNotNull(label(resetWarning()));
        assertNull(label(KEY));
        assertNull(label(VALUE));
        assertOriginalValues();
        tap(activity.getString(android.R.string.cancel));
        assertNull(label(I18n.get(S.BACKUP_APPLY)));
        assertNotNull(label(I18n.get(S.BACKUP_REVIEW)));
        assertOriginalValues();

        tap(I18n.get(S.BACKUP_REVIEW));
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
        assertNotNull(label(resetWarning()));
        assertOriginalValues();
        confirm();
        assertEquals(0, AbLab.overrideCount());
        assertTrue(saved.getAll().isEmpty());
        assertEquals(0, new JSONObject(Prefs.export()).getJSONObject(SettingsBackup.OVERRIDES).length());
    }

    @Test public void nonemptySnapshotRestoresExactValuesAndRemovesLaterEntries() throws Exception {
        AbLab.set(KEY, 'S', VALUE);
        AbLab.set(OTHER, 'Z', "false");
        String snapshot = Prefs.export();
        JSONObject entries = new JSONObject(snapshot).getJSONObject(SettingsBackup.OVERRIDES);
        assertEquals(2, entries.length());
        assertEquals("S:" + VALUE, entries.getString(KEY));
        assertEquals("Z:false", entries.getString(OTHER));
        AbLab.clearAll();
        AbLab.set("qa_only_later", 'I', "48");
        review(snapshot);
        assertNotNull(label(I18n.get(S.AB_LAB_TITLE)));
        assertNull(label(resetWarning()));
        assertEquals(1, AbLab.overrideCount());
        assertEquals("I:48", saved.getString("qa_only_later", null));
        confirm();
        assertOriginalValues();
        assertFalse(saved.contains("qa_only_later"));
    }

    @Test public void legacyPartialImportChangesOnlyTheNamedSetting() throws Exception {
        AbLab.set(KEY, 'S', VALUE);
        AbLab.set(OTHER, 'Z', "false");
        String legacy = new JSONObject().put("module", "TiktokPatchXposed")
                .put(Prefs.HIDE_PHOTOS, !originalPhotos).toString();
        review(legacy);
        assertNull(label(resetWarning()));
        assertNull(label(I18n.get(S.BACKUP_OTHER)));
        assertEquals(originalPhotos, Prefs.on(Prefs.HIDE_PHOTOS));
        assertOriginalValues();
        confirm();
        assertEquals(!originalPhotos, Prefs.on(Prefs.HIDE_PHOTOS));
        assertOriginalValues();
    }

    private void assertOriginalValues() throws Exception {
        assertEquals(2, AbLab.overrideCount());
        JSONObject active = AbLab.exportOverrides();
        assertEquals("S:" + VALUE, active.getString(KEY));
        assertEquals("Z:false", active.getString(OTHER));
        assertEquals(2, saved.getAll().size());
        assertEquals("S:" + VALUE, saved.getString(KEY, null));
        assertEquals("Z:false", saved.getString(OTHER, null));
    }

    private String resetWarning() {
        return I18n.get(S.AB_LAB_TITLE) + " · " + I18n.get(S.AB_LAB_RESET_ALL);
    }

    private void review(String data) throws Exception {
        tap(I18n.get(S.MORE));
        tap(I18n.get(S.BACKUP_IMPORT));
        EditText field = (EditText) find(decor, v -> v instanceof EditText);
        assertNotNull(field);
        field.setText(data);
        tap(I18n.get(S.BACKUP_REVIEW));
        await(() -> label(I18n.get(S.BACKUP_APPLY)) != null);
    }

    private void confirm() throws Exception {
        tap(I18n.get(S.BACKUP_APPLY));
        await(() -> label(I18n.get(S.BACKUP_EXPORT)) != null && label(I18n.get(S.BACKUP_REVIEW)) == null);
    }

    private void tap(String text) {
        View target = label(text);
        assertNotNull(text, target);
        while (!target.isClickable() && target.getParent() instanceof View) target = (View) target.getParent();
        assertTrue(text, target.performClick());
        settle();
    }

    private View label(String text) {
        return find(decor, v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()));
    }

    private static View find(View view, Predicate<View> match) {
        if (view.getVisibility() != View.VISIBLE) return null;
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
        fail("Backup review did not reach the expected screen");
    }
}
