package com.golda.patchertiktok;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AbLabTest {
    @Before
    public void setUp() {
        AbLab.resetForTest();
        Prefs.set(Prefs.AB_LAB, true);
    }

    @After
    public void tearDown() {
        AbLab.resetForTest();
        Prefs.set(Prefs.AB_LAB, false);
    }

    @Test
    public void storesOverridesAndRespectsTypes() {
        AbLab.set("flag_bool", 'Z', "true");
        AbLab.set("flag_int", 'I', "42");
        AbLab.set("flag_str", 'S', "hello");
        AbLab.set("flag_json", 'O', "{\"a\":1}");

        assertEquals("true", AbLab.overrideValue("flag_bool", 'Z'));
        assertEquals("true", AbLab.overrideValue("flag_bool", 'I'));
        assertNull(AbLab.overrideValue("flag_bool", 'S'));
        assertEquals("42", AbLab.overrideValue("flag_int", 'I'));
        assertEquals("42", AbLab.overrideValue("flag_int", 'D'));
        assertEquals("hello", AbLab.overrideValue("flag_str", 'S'));
        assertEquals("{\"a\":1}", AbLab.overrideValue("flag_json", 'O'));
        assertEquals(4, AbLab.overrideCount());

        AbLab.clear("flag_int");
        assertNull(AbLab.overrideValue("flag_int", 'I'));
        assertEquals(3, AbLab.overrideCount());
    }

    @Test
    public void inactiveWhenSwitchOff() {
        AbLab.set("flag_bool", 'Z', "true");
        Prefs.set(Prefs.AB_LAB, false);
        assertNull(AbLab.overrideValue("flag_bool", 'Z'));
    }

    @Test
    public void observesLiveReadsAndAvoidsDuplicates() {
        AbLab.observe("key_a", 'Z', "false");
        AbLab.observe("key_a", 'Z', "false");
        AbLab.observe("key_b", 'I', "7");
        assertEquals("Z:false", AbLab.seenOf("key_a"));
        assertEquals("I:7", AbLab.seenOf("key_b"));
        assertEquals(2, AbLab.seenCount());
    }

    @Test
    public void holdbackTripsAtThreeRecentShortLaunches() {
        long now = 1_700_000_000_000L;
        assertFalse(AbLab.evaluateHoldback(null, now));
        assertFalse(AbLab.evaluateHoldback("2 " + (now - 60_000L), now));
        assertTrue(AbLab.evaluateHoldback("3 " + (now - 60_000L), now));
        // Outside the 10-minute window it expires.
        assertFalse(AbLab.evaluateHoldback("3 " + (now - 20 * 60_000L), now));
    }

    @Test public void manualRestartCannotClearAnActiveHoldbackOrTripANewOne() throws Exception {
        java.io.File file = java.io.File.createTempFile("lab-launches", ".txt");
        java.lang.reflect.Field path = AbLab.class.getDeclaredField("holdbackFile");
        java.lang.reflect.Field hold = AbLab.class.getDeclaredField("heldBack");
        path.setAccessible(true);
        hold.setAccessible(true);
        path.set(null, file);
        try {
            long now = System.currentTimeMillis();
            String old = "3 " + now;
            java.nio.file.Files.write(file.toPath(), old.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            hold.setBoolean(null, true);
            AbLab.plannedRestart();
            assertTrue(AbLab.heldBack());
            assertEquals(old, new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            hold.setBoolean(null, false);
            AbLab.plannedRestart();
            assertTrue(new String(java.nio.file.Files.readAllBytes(file.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8).startsWith("0 "));
            assertFalse(AbLab.evaluateHoldback("3 " + (now + 5), now));
            assertFalse(AbLab.evaluateHoldback("9 " + now, now));
        } finally {
            java.nio.file.Files.deleteIfExists(file.toPath());
        }
    }

    @Test public void retryNotifiesOnceAndMakesExistingValuesPendingWithoutRewritingThem() throws Exception {
        AbLab.set("flag", 'I', "7");
        java.lang.reflect.Field held = AbLab.class.getDeclaredField("heldBack");
        held.setAccessible(true);
        held.setBoolean(null, true);
        String paused = AbLab.snapshot();
        int[] callbacks = {0};
        Runnable listener = () -> callbacks[0]++;
        Prefs.listen(listener);
        try {
            assertNull(AbLab.overrideValue("flag", 'I'));
            AbLab.applyAgain();
            assertFalse(AbLab.heldBack());
            assertFalse(paused.equals(AbLab.snapshot()));
            assertEquals("I:7", AbLab.overrideOf("flag"));
            AbLab.applyAgain();
            assertEquals(1, callbacks[0]);
        } finally {
            Prefs.unlisten(listener);
        }
    }

    @Test public void overrideSnapshotsAreStableAndCannotCollideWithEmbeddedSeparators() {
        AbLab.set("a", 'S', "foo;b=S:bar");
        java.util.Map<String, String> before = AbLab.overrides();
        String combined = AbLab.snapshot();
        AbLab.set("a", 'S', "foo");
        AbLab.set("b", 'S', "bar");
        assertFalse(combined.equals(AbLab.snapshot()));
        assertEquals(1, before.size());
        assertEquals("S:foo;b=S:bar", before.get("a"));
        assertEquals("S:foo", AbLab.overrideOf("a"));
        assertNull(AbLab.overrideOf(null));
        assertNull(AbLab.overrideOf("unused"));
    }

    @Test public void valueSearchIsCaseInsensitiveAndSkipsTheType() {
        assertTrue(AbLabCatalog.valueContains("S:MyValue", "yval"));
        assertTrue(AbLabCatalog.valueContains("S:Привет", "РИВ"));
        assertFalse(AbLabCatalog.valueContains("Z:true", "Z:"));
        assertFalse(AbLabCatalog.valueContains(null, "value"));
        assertFalse(AbLabCatalog.valueContains("S:", "s"));
    }

    @Test
    public void mapsConfigTypeNames() {
        assertEquals('Z', AbLab.typeCode("BOOLEAN"));
        assertEquals('I', AbLab.typeCode("INT"));
        assertEquals('J', AbLab.typeCode("LONG"));
        assertEquals('F', AbLab.typeCode("FLOAT"));
        assertEquals('D', AbLab.typeCode("DOUBLE"));
        assertEquals('S', AbLab.typeCode("STRING"));
        assertEquals('O', AbLab.typeCode("OBJECT"));
        assertEquals('O', AbLab.typeCode("STRING_ARRAY"));
    }

    @Test
    public void stringOverrideConvertsCleanlyInAbOverrides() {
        assertEquals(Boolean.TRUE, AbOverrides.convert("1", boolean.class, null));
        assertEquals(Boolean.FALSE, AbOverrides.convert("0", boolean.class, null));
        assertEquals(1, AbOverrides.convert("true", int.class, null));
        assertEquals(0L, AbOverrides.convert("false", long.class, null));
    }

    @Test
    public void describesCuratedAndUnknownFlags() {
        assertTrue(AbLabCatalog.isFeatured("feed_support_3x_speed"));
        assertTrue(AbLabCatalog.describe("feed_support_3x_speed", new java.util.Locale("ru")).contains("3x"));
        assertTrue(AbLabCatalog.describe("feed_support_3x_speed", java.util.Locale.US).contains("3x"));
        assertEquals("Комментарии · New emoji test",
                AbLabCatalog.describe("comment_new_emoji_test", new java.util.Locale("ru")));
        assertEquals("LIVE · Preview HD UI",
                AbLabCatalog.describe("live_preview_hd_ui", java.util.Locale.US));
    }
}
