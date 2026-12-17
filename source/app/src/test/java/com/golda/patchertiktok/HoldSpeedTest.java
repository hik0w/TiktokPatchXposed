package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

public class HoldSpeedTest {
    private static final String POST = "com.ss.android.ugc.aweme.feed.model.VideoItemParams#getAweme";
    static class Edge {
        public void start(float x, float y) { }
        public void other(float x, float y) { }
        public void speed(float value) { }
        public void release(boolean locked) { }
    }
    static class Overloaded {
        public void start(float x, float y) { }
        public void speed(float value) { }
        public void speed(int value) { }
    }
    static class Ambiguous {
        public void start(float x, float y) { }
        public void speed(float value) { }
        public void second(float value) { }
    }

    private static List<String> calls(Class<?> owner, String name) {
        switch (name) {
            case "speed": case "second": return Arrays.asList(POST, "Player#getSpeed");
            case "start": return Arrays.asList(POST, "android.view.View#getWidth",
                    "java.lang.System#currentTimeMillis", owner.getName() + "#speed");
            case "release": return Arrays.asList(POST, owner.getName() + "#speed");
            default: return Collections.emptyList();
        }
    }

    @Test public void resolvesOnlyTheVerifiedGestureAndSetter() {
        Method[] route = HoldSpeed.locate(Edge.class, name -> calls(Edge.class, name));
        assertNotNull(route);
        assertEquals("start", route[0].getName());
        assertEquals("speed", route[1].getName());
        assertNull(HoldSpeed.locate(Overloaded.class, name -> calls(Overloaded.class, name)));
        assertNull(HoldSpeed.locate(Ambiguous.class, name -> calls(Ambiguous.class, name)));
        assertNull(HoldSpeed.locate(Edge.class, name -> calls(Edge.class, name.equals("other") ? "start" : name)));
        assertNull(HoldSpeed.locate(Edge.class, name -> calls(Edge.class, name.equals("start") ? "release" : name)));
        assertNull(HoldSpeed.locate(Edge.class, name -> name.equals("speed")
                ? Arrays.asList(POST, "Player#getSpeedFactor") : calls(Edge.class, name)));
    }

    @Test public void onlyTwoTimesAtGestureStartIsAdjustedAndTheReleaseIsNeverTouched() throws Exception {
        HoldSpeed.Gate gate = new HoldSpeed.Gate();
        Edge source = new Edge(), second = new Edge();
        assertFalse(gate.accepts(source, 2f));
        gate.enter(source);
        try {
            assertTrue(gate.accepts(source, 2f));
            for (Object value : Arrays.asList(1f, 1.25f, 1.5f, 3f, Float.NaN, 2d, 2, null)) {
                assertFalse(gate.accepts(source, value));
            }
            assertFalse(gate.accepts(second, 2f));
            AtomicBoolean offThread = new AtomicBoolean(true);
            Thread thread = new Thread(() -> offThread.set(gate.accepts(source, 2f)));
            thread.start();
            thread.join();
            assertFalse(offThread.get());
            gate.enter(second);
            assertTrue(gate.accepts(second, 2f));
            assertFalse(gate.accepts(source, 2f));
            gate.leave();
            assertTrue(gate.accepts(source, 2f));
        } finally {
            gate.leave();
        }
        for (float previous : new float[]{.5f, 1f, 1.5f, 2f, 2.5f, 3f}) {
            assertFalse(gate.accepts(source, previous));
        }
    }

    @Test public void invalidValuesDoNotChangeThePlayerOrTheSavedSelection() {
        long origin = Prefs.number(Prefs.HOLD_SPEED);
        boolean enabled = Prefs.on(Prefs.EXTRA_GESTURES);
        try {
            Prefs.set(Prefs.EXTRA_GESTURES, true);
            for (int choice : HoldSpeed.CHOICES) {
                Prefs.setNumber(Prefs.HOLD_SPEED, choice);
                assertEquals(choice, Prefs.number(Prefs.HOLD_SPEED));
                assertEquals(choice != 0, HoldSpeed.enabled());
            }
            Prefs.setNumber(Prefs.HOLD_SPEED, 150);
            for (long value : new long[]{-1, 1, 100, 124, 176, 200, 350, Long.MAX_VALUE, (1L << 32) + 150}) {
                assertFalse(HoldSpeed.valid(value));
                Prefs.setNumber(Prefs.HOLD_SPEED, value);
                assertEquals(150, Prefs.number(Prefs.HOLD_SPEED));
            }
            Prefs.set(Prefs.EXTRA_GESTURES, false);
            assertFalse(HoldSpeed.enabled());
            assertEquals("1,5×", SpeedInput.label(1.5f, Locale.forLanguageTag("ru")));
        } finally {
            Prefs.setNumber(Prefs.HOLD_SPEED, origin);
            Prefs.set(Prefs.EXTRA_GESTURES, enabled);
        }
    }
}
