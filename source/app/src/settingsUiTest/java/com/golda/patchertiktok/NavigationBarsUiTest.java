package com.golda.patchertiktok;

import static com.golda.patchertiktok.NavigationBars.Kind.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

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
import java.util.concurrent.atomic.AtomicInteger;

/** The only hierarchy in these tests belongs to the test Activity. No TikTok session or Xposed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
@LooperMode(LooperMode.Mode.PAUSED)
public class NavigationBarsUiTest {
    private ActivityController<Activity> controller;
    private Activity host;
    private NavigationBars bars;
    private LinearLayout row;
    private View home, friends, create, inbox, profile, top;

    private View button(String tag) {
        View target = new View(host);
        row.addView(target, new LinearLayout.LayoutParams(0, 100, 1));
        bars.bind(target, NavigationBars.bottomKind(tag));
        return target;
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS);
    }

    @Before public void setup() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        host = controller.get();
        bars = new NavigationBars();
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        top = new FrameLayout(host);
        root.addView(top, new LinearLayout.LayoutParams(-1, 120));
        row = new LinearLayout(host);
        root.addView(row, new LinearLayout.LayoutParams(-1, 100));
        home = button("HOME");
        friends = button("FRIENDS_TAB");
        create = button("PUBLISH");
        inbox = button("NOTIFICATION");
        profile = button("USER");
        bars.bind(top, TOP);
        host.setContentView(root);
        settle();
        assertTrue(top.isAttachedToWindow());
        assertTrue(home.getWidth() > 0);
    }

    @After public void close() {
        controller.close();
    }

    @Test public void dimmingIsIndependentAndNeverAccumulatesOrTouchesOtherControls() {
        int initial = home.getWidth();
        home.setAlpha(.73f);
        inbox.setAlpha(.27f);
        AtomicInteger clicks = new AtomicInteger();
        inbox.setOnLongClickListener(v -> { clicks.incrementAndGet(); return true; });
        bars.configure(true, false, false, false);
        assertEquals(NavigationBars.DIM, top.getAlpha(), .001f);
        assertEquals(.73f, home.getAlpha(), .001f);
        bars.configure(false, true, false, false);
        assertEquals(1f, top.getAlpha(), .001f);
        for (int i = 0; i < 10; i++) {
            bars.bind(home, BOTTOM);
            bars.configure(false, true, false, false);
        }
        settle();
        assertEquals(NavigationBars.DIM, home.getAlpha(), .001f);
        assertEquals(.27f, inbox.getAlpha(), .001f);
        assertEquals(NavigationBars.DIM, profile.getAlpha(), .001f);
        assertEquals(1f, row.getAlpha(), .001f);
        assertEquals(initial, home.getWidth());
        assertTrue(inbox.performLongClick());
        assertEquals(1, clicks.get());
        profile.setAlpha(.2f); // TikTok started a fade while dimming was active.
        bars.configure(false, false, false, false);
        assertEquals(.2f, profile.getAlpha(), .001f);
        assertEquals(.73f, home.getAlpha(), .001f);
        assertEquals(.27f, inbox.getAlpha(), .001f);
    }

    @Test public void hidingUsesTagsNotOrderAndReleasesSlotsInAWeightedBar() {
        int initial = home.getWidth();
        bars.configure(false, false, true, false);
        settle();
        assertEquals(View.GONE, friends.getVisibility());
        assertEquals(View.VISIBLE, create.getVisibility());
        assertTrue(home.getWidth() > initial);
        bars.configure(true, true, false, true);
        assertEquals(View.VISIBLE, friends.getVisibility());
        assertEquals(View.GONE, create.getVisibility());
        bars.configure(false, false, true, true);
        settle();
        assertFalse(friends.isShown());
        assertFalse(create.isShown());
        for (View tab : new View[]{home, inbox, profile}) assertTrue(tab.isShown());
        bars.bind(friends, NavigationBars.bottomKind("SHOP"));
        bars.bind(create, NavigationBars.bottomKind("DISCOVER"));
        assertTrue(friends.isShown());
        assertTrue(create.isShown());
        assertEquals(BOTTOM, NavigationBars.bottomKind("FRIENDS_FEED"));
        assertEquals(BOTTOM, NavigationBars.bottomKind("PUBLISH_PREVIEW"));
        assertNull(NavigationBars.bottomKind(null));
        assertNull(NavigationBars.bottomKind(1));
        assertNull(NavigationBars.bottomKind(""));
        bars.configure(false, false, false, false);
        settle();
        assertEquals(initial, home.getWidth());
    }

    @Test public void alreadyHiddenViewsStayHiddenAndTikTokChangesAreNotUndone() {
        friends.setVisibility(View.GONE);
        create.setVisibility(View.INVISIBLE);
        bars.configure(true, true, true, true);
        bars.configure(false, false, false, false);
        assertEquals(View.GONE, friends.getVisibility());
        assertEquals(View.INVISIBLE, create.getVisibility());
        friends.setVisibility(View.VISIBLE);
        bars.configure(false, false, true, false);
        assertEquals(View.GONE, friends.getVisibility());
        friends.setVisibility(View.INVISIBLE);
        bars.configure(false, false, false, false);
        assertEquals(View.INVISIBLE, friends.getVisibility());
    }

    @Test public void rebindAndReattachReapplyOnlyActiveEffectsAndReleaseOldTargets() {
        friends.setAlpha(.9f);
        bars.configure(false, true, true, true);
        row.removeView(friends);
        assertEquals(View.VISIBLE, friends.getVisibility());
        assertEquals(.9f, friends.getAlpha(), .001f);
        row.addView(friends);
        assertEquals(View.GONE, friends.getVisibility());
        assertEquals(NavigationBars.DIM, friends.getAlpha(), .001f);
        bars.bind(friends, null);
        assertTrue(friends.isShown());
        assertEquals(.9f, friends.getAlpha(), .001f);
        View fresh = new View(host);
        bars.bind(fresh, FRIENDS);
        assertEquals(View.VISIBLE, fresh.getVisibility());
        row.addView(fresh);
        assertEquals(View.GONE, fresh.getVisibility());
        bars.configure(false, false, false, false);
        assertTrue(fresh.isShown());
        assertEquals(1f, fresh.getAlpha(), .001f);
        row.removeView(fresh);
        row.addView(fresh);
        assertTrue(fresh.isShown());
    }

    @Test public void unknownUpperLayoutDoesNotDimTheActivityOrAnUnrelatedParent() {
        HorizontalScrollView strip = new HorizontalScrollView(host);
        FrameLayout container = (FrameLayout) top;
        container.setId(0x7f0a6f86); // Coincidental ID without TikTok's matching resource name.
        container.addView(strip);
        assertSame(strip, NavigationBars.topTarget(strip));
        container.setId(android.R.id.content);
        assertSame(strip, NavigationBars.topTarget(strip));
    }

    interface FactoryInput { }
    static class Valid {
        public View build(FactoryInput input) { return null; }
        public View byId(int id) { return null; }
        public static View helper(FactoryInput input) { return null; }
    }
    static class Ambiguous {
        public View first(FactoryInput input) { return null; }
        public View second(FactoryInput input) { return null; }
    }

    @Test public void onlyOneUnambiguousFactoryIsEligible() {
        assertEquals("build", NavigationBars.factory(Valid.class).getName());
        assertNull(NavigationBars.factory(Ambiguous.class));
        assertNull(NavigationBars.factory(null));
        assertNull(NavigationBars.factory(Object.class));
    }
}
