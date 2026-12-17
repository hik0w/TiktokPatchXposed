package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.Locale;

public class SpeedInputTest {
    @Test public void existingCommaListsAndNewSingleDecimalsStayDistinct() {
        SpeedInput old = new SpeedInput("1,2", false);
        assertEquals("1 2", old.stored());
        assertTrue(old.checked(1f));
        assertTrue(old.checked(2f));
        assertFalse(old.checked(1.2f));
        assertEquals(1.2f, SpeedInput.single("1,2"), 0f);
        assertEquals(1.25f, SpeedInput.single("1.25×"), 0f);
        assertEquals(0.75f, SpeedInput.single("٠٫٧٥"), 0f);
        assertEquals(2.5f, SpeedInput.single("۲٫۵"), 0f);
        assertEquals(1.75f, SpeedInput.single("１．７５x"), 0f);
    }

    @Test public void checksAreImmediateAndResetRestoresTikTokInsteadOfCopyingAPreset() {
        SpeedInput editor = new SpeedInput("", true);
        assertTrue(editor.isNative());
        assertTrue(editor.checked(3f));
        assertEquals("", editor.stored());
        assertTrue(editor.toggle(0.75f));
        assertEquals("0.5 0.75 1 1.5 2 3", editor.stored());
        assertTrue(editor.add(1.65f));
        assertFalse(editor.add(1.65f));
        assertTrue(editor.toggle(1.65f));
        assertTrue(editor.options.contains(1.65f));
        assertTrue(editor.toggle(1.65f));
        assertEquals("0.5 0.75 1 1.5 1.65 2 3", editor.stored());
        editor.reset();
        assertTrue(editor.isNative());
        assertEquals("", editor.stored());
        assertFalse(editor.options.contains(1.65f));
        assertFalse(new SpeedInput("", false).checked(3f));
    }

    @Test public void typosAndLastRemovalDoNotChangeTheList() {
        SpeedInput editor = new SpeedInput("1.5", false);
        assertFalse(editor.toggle(1.5f));
        assertFalse(editor.toggle(1.91f));
        assertFalse(editor.add(Float.NaN));
        assertFalse(editor.add(4f));
        assertEquals("1.5", editor.stored());
        for (String invalid : new String[]{null, "", "0", "0.24", "3,01", "bad", "1.5 2", "1,5,2", "1e2", "1..2"}) {
            assertTrue(invalid, Float.isNaN(SpeedInput.single(invalid)));
        }
        assertTrue(editor.add(0.25f));
        assertTrue(editor.add(3f));
        assertEquals("0.25 1.5 3", editor.stored());
    }

    @Test public void preservesCustomValuesAndDisplaysEveryInterfaceLocale() {
        for (String code : I18n.tables().keySet()) {
            Locale locale = Locale.forLanguageTag(code);
            for (float value : new float[]{0.25f, 0.5f, 0.6666667f, 1f, 1.2f, 1.75f, 2.5f, 3f}) {
                assertEquals(code, value, SpeedInput.single(SpeedInput.label(value, locale)), 0f);
            }
        }
        for (String raw : new String[]{"1,2", "3,0.25", "0.75, 1, 1.25, 1.5, 2, 3", "5e-1; 1\n1.25\t2",
                "-1, -0.0, 0, 0.1, 0.25, 1, 3, 4, 100", "1.2 1.55 0.6666667"}) {
            assertEquals(raw, PlaybackSpeed.parseSpeeds(raw), PlaybackSpeed.parseSpeeds(new SpeedInput(raw, false).stored()));
        }
        assertEquals(Arrays.asList(1f, 2f), PlaybackSpeed.parseSpeeds("1,2"));
    }
}
