package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;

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

import java.util.concurrent.TimeUnit;

/** Send pointer input through the owning row, including the overlay area around the thumb. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ToggleUiTest {
    private ActivityController<Activity> lifecycle;
    private FrameLayout action;
    private Toggle toggle;
    private int changes;
    private boolean reject;
    private long down;

    @Before public void setup() {
        lifecycle = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = lifecycle.get();
        action = new FrameLayout(activity);
        action.setContentDescription("Функция");
        action.setMinimumHeight(104);
        TextView label = new TextView(activity);
        label.setText("Функция");
        action.addView(label, new FrameLayout.LayoutParams(300, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        toggle = new Toggle(activity, Palette.preview(false, false, 0));
        toggle.bind(action);
        action.addView(toggle, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        action.setOnClickListener(v -> {
            if (reject) return;
            changes++;
            toggle.setChecked(!toggle.checked(), true);
        });
        activity.setContentView(action, new FrameLayout.LayoutParams(620, 120));
        settle();
        assertTrue(toggle.getWidth() > 0);
        assertTrue(action.getHeight() >= 96);
        assertTrue(action.getWidth() >= 96);
    }

    @After public void close() { lifecycle.close(); }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(340, TimeUnit.MILLISECONDS);
    }

    // x and y are relative to the center of the switch, in units of track width/height.
    private void event(int kind, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (kind == MotionEvent.ACTION_DOWN) down = now;
        MotionEvent e = MotionEvent.obtain(down, now, kind,
                toggle.getLeft() + toggle.getWidth() * (x + .5f),
                toggle.getTop() + toggle.getHeight() * (y + .5f), 0);
        try { action.dispatchTouchEvent(e); }
        finally { e.recycle(); }
        shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS);
    }

    private void swipe(float x1, float x2) {
        event(MotionEvent.ACTION_DOWN, x1, 0);
        event(MotionEvent.ACTION_MOVE, x2, 0);
        event(MotionEvent.ACTION_UP, x2, 0);
        settle();
    }

    private void check(boolean expected, int count) {
        assertEquals(count, changes);
        assertEquals(expected, toggle.checked());
        AccessibilityNodeInfo info = action.createAccessibilityNodeInfo();
        assertEquals("android.widget.Switch", info.getClassName().toString());
        assertTrue(info.isCheckable());
        assertEquals(expected, info.isChecked());
        assertEquals("Функция", info.getContentDescription());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, toggle.getImportantForAccessibility());
    }

    private int centerPixel(boolean end) {
        Bitmap frame = Bitmap.createBitmap(toggle.getWidth(), toggle.getHeight(), Bitmap.Config.ARGB_8888);
        try {
            toggle.draw(new Canvas(frame));
            int x = toggle.getHeight()/2;
            return frame.getPixel(end ? toggle.getWidth()-x : x, toggle.getHeight()/2);
        } finally { frame.recycle(); }
    }

    @Test public void tappingThumbAndRowAndAccessibilityEachChangesStateExactlyOnce() {
        check(false, 0);
        swipe(0, 0);
        check(true, 1);
        swipe(-2, -2);
        check(false, 2);
        assertTrue(action.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        settle();
        check(true, 3);
    }

    @Test public void dragCommitsOnlyOnReleaseAndNoOpDragDoesNotToggleAgain() {
        assertEquals(0xFFFFFFFF, centerPixel(false));
        event(MotionEvent.ACTION_DOWN, -.25f, 0);
        event(MotionEvent.ACTION_MOVE, .35f, 0);
        check(false, 0);
        event(MotionEvent.ACTION_UP, .35f, 0);
        settle();
        check(true, 1);
        assertEquals(0xFFFFFFFF, centerPixel(true));
        swipe(-.25f, .4f);
        check(true, 1);
        swipe(.25f, -.3f);
        check(false, 2);
    }

    @Test public void verticalScrollCancelAndReversalRestoreOriginalState() {
        event(MotionEvent.ACTION_DOWN, 0, 0);
        event(MotionEvent.ACTION_MOVE, .09f, 1);
        event(MotionEvent.ACTION_UP, .3f, 1);
        check(false, 0);
        event(MotionEvent.ACTION_DOWN, -.25f, 0);
        event(MotionEvent.ACTION_MOVE, .4f, 0);
        event(MotionEvent.ACTION_CANCEL, .4f, 0);
        settle();
        check(false, 0);
        assertEquals(0xFFFFFFFF, centerPixel(false));
        event(MotionEvent.ACTION_DOWN, -.25f, 0);
        event(MotionEvent.ACTION_MOVE, .4f, 0);
        event(MotionEvent.ACTION_MOVE, -.25f, 0);
        event(MotionEvent.ACTION_UP, -.25f, 0);
        settle();
        check(false, 0);
    }

    @Test public void rejectedOrReboundRowsNeverCommitTheGesture() {
        reject = true;
        swipe(-.25f, .4f);
        check(false, 0);
        assertEquals(0xFFFFFFFF, centerPixel(false));
        reject = false;
        event(MotionEvent.ACTION_DOWN, -.25f, 0);
        event(MotionEvent.ACTION_MOVE, .4f, 0);
        toggle.setChecked(false, false);
        event(MotionEvent.ACTION_UP, .4f, 0);
        settle();
        check(false, 0);
        action.setEnabled(false);
        swipe(-.2f, .35f);
        check(false, 0);
    }

    @Test public void rtlMirrorsBothPositionsAndDragDirection() {
        action.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        toggle.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        settle();
        assertEquals(0xFFFFFFFF, centerPixel(true));
        swipe(.25f, -.35f);
        check(true, 1);
        assertEquals(0xFFFFFFFF, centerPixel(false));
        swipe(-.25f, .35f);
        check(false, 2);
    }

    @Test public void fastTapsAndDetachLeaveTheRenderedStateConsistent() {
        for (int i = 0; i < 5; i++) {
            event(MotionEvent.ACTION_DOWN, 0, 0);
            event(MotionEvent.ACTION_UP, 0, 0);
        }
        check(true, 5);
        action.removeView(toggle);
        assertEquals(0xFFFFFFFF, centerPixel(true));
    }
}
