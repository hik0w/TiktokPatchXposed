package com.golda.patchertiktok;

import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.concurrent.TimeUnit;

/** Send touch input through the real scrolling parent so it can intercept a vertical swipe. */
final class SettingsGesture {
    private SettingsGesture() { }

    static void swipe(View parent, View target, float dxDp, float dyDp) {
        int[] origin = new int[2], position = new int[2];
        parent.getLocationInWindow(origin);
        target.getLocationInWindow(position);
        float x = position[0] - origin[0] + target.getWidth() / 2f;
        float y = position[1] - origin[1] + target.getHeight() / 2f;
        float dp = target.getResources().getDisplayMetrics().density;
        long down = SystemClock.uptimeMillis();
        for (int kind : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            float offset = kind == MotionEvent.ACTION_DOWN ? 0 : dp;
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind,
                    x + dxDp * offset, y + dyDp * offset, 0);
            try { parent.dispatchTouchEvent(e); }
            finally { e.recycle(); }
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS);
        }
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
    }
}
