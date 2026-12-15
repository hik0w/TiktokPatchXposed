package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.view.View;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class QuickRepostGuardTest {
    private static final String HOLD = "Long press detected on digg button for aweme: ";
    private static final String PANEL = "long_press_like_panel";

    public abstract static class Heart {
        public final boolean longPress(View view) { return false; }
        public final boolean share(View view) { return false; }
        public final void like(View view) { }
        public final boolean overload(View view) { return false; }
        public final boolean overload() { return false; }
        public final boolean otherParameter(Object value) { return false; }
        public final Boolean boxed(View view) { return false; }
        public static boolean utility(View view) { return false; }
        public abstract boolean abstractAction(View view);
    }

    private static String own(String method) { return Heart.class.getName() + "#" + method; }

    @Test public void twoExactMarkersSelectOnlyTheHeartHold() throws Exception {
        List<String> queries = new ArrayList<>();
        Method found = QuickRepostGuard.find(Heart.class, marker -> {
            queries.add(marker);
            return Arrays.asList("other.Heart#share", own("longPress"));
        });
        assertEquals(Heart.class.getDeclaredMethod("longPress", View.class), found);
        assertEquals(Arrays.asList(HOLD, PANEL), queries);
    }

    @Test public void refuseDifferentOrAmbiguousMethodsForEitherMarker() {
        assertNull(QuickRepostGuard.find(Heart.class, key ->
                Collections.singletonList(own(HOLD.equals(key) ? "longPress" : "share"))));
        for (String marker : Arrays.asList(HOLD, PANEL)) {
            assertNull(QuickRepostGuard.find(Heart.class, key -> marker.equals(key)
                    ? Arrays.asList(own("longPress"), own("share")) : Collections.singletonList(own("longPress"))));
            assertNull(QuickRepostGuard.find(Heart.class, key -> marker.equals(key)
                    ? Collections.emptyList() : Collections.singletonList(own("longPress"))));
        }
    }

    @Test public void onlyAnExactOwnerCountsAndAMissSkipsTheSecondLookup() {
        List<String> queries = new ArrayList<>();
        assertNull(QuickRepostGuard.find(Heart.class, marker -> {
            queries.add(marker);
            return Arrays.asList(Heart.class.getName() + "$Nested#longPress", "other.Heart#longPress");
        }));
        assertEquals(Collections.singletonList(HOLD), queries);
    }

    @Test public void ambiguousAndMismatchedSignaturesNeverReachTheSecondScan() {
        for (String method : Arrays.asList("like", "overload", "otherParameter", "boxed", "utility",
                "abstractAction", "notPresent")) {
            assertNull(method, QuickRepostGuard.find(Heart.class, key -> {
                assertEquals(HOLD, key);
                return Collections.singletonList(own(method));
            }));
        }
    }

    @Test public void consumeLongPressAndRespectLiveDisable() throws Exception {
        boolean original = Prefs.on(Prefs.BLOCK_HOLD_REPOST);
        try {
            Method method = Heart.class.getDeclaredMethod("longPress", View.class);
            QuickRepostGuard hook = new QuickRepostGuard();
            Prefs.set(Prefs.BLOCK_HOLD_REPOST, true);
            Hooks.Call blocked = new Hooks.Call(method, null, null);
            hook.before(blocked);
            assertTrue(blocked.returnEarly);
            assertEquals(Boolean.TRUE, blocked.getResult());
            Prefs.set(Prefs.BLOCK_HOLD_REPOST, false);
            Hooks.Call allowed = new Hooks.Call(method, null, null);
            hook.before(allowed);
            assertFalse(allowed.returnEarly);
            assertNull(allowed.getResult());
        } finally {
            Prefs.set(Prefs.BLOCK_HOLD_REPOST, original);
        }
    }
}
