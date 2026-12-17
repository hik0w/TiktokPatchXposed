package com.golda.patchertiktok;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * The row owns the setting, accessibility focus and click action. Only a gesture starting on
 * the visible switch can drag its thumb. A vertical gesture belongs to the scrolling list.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class Toggle extends View {
    private static final Interpolator EASE = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Palette palette;
    private final int slop;
    private View action;
    private ValueAnimator animator, pressure;
    private boolean checked, tracking, dragging;
    private float progress, pressed, startX, startY, startPosition;

    Toggle(Context context, Palette palette) {
        super(context);
        this.palette = palette;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
    }

    /** The target is the entire row, or just the switch button if the title opens an editor. */
    void bind(View target) {
        action = target;
        target.setFocusable(true);
        target.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(checked);
            }
        });
    }

    boolean checked() { return checked; }

    void setChecked(boolean value, boolean animate) {
        boolean changed = value != checked;
        checked = value;
        if (!animate) {
            clearTouch();
            settle();
            return;
        }
        if (changed && action != null && isAttachedToWindow()) {
            int feedback = android.os.Build.VERSION.SDK_INT >= 34
                    ? (value ? HapticFeedbackConstants.TOGGLE_ON : HapticFeedbackConstants.TOGGLE_OFF)
                    : HapticFeedbackConstants.CLOCK_TICK;
            action.performHapticFeedback(feedback);
        }
        moveToState();
    }

    private boolean motion() {
        return isAttachedToWindow() && ModSettingsActivity.motion();
    }

    private void moveToState() {
        if (animator != null) animator.cancel();
        float end = checked ? 1f : 0f;
        if (progress == end || !motion()) {
            progress = end;
            invalidate();
            return;
        }
        // A second tap changes direction at the current position, including mid-drag.
        animator = ValueAnimator.ofFloat(progress, end);
        animator.setDuration(100 + Math.round(85 * Math.abs(end - progress)));
        animator.setInterpolator(EASE);
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void press(boolean down) {
        if (pressure != null) pressure.cancel();
        float end = down ? 1f : 0f;
        if (!motion()) {
            pressed = 0f;
            invalidate();
            return;
        }
        if (pressed == end) return;
        pressure = ValueAnimator.ofFloat(pressed, end);
        pressure.setDuration(down ? 85 : 130);
        pressure.setInterpolator(EASE);
        pressure.addUpdateListener(a -> {
            pressed = (float) a.getAnimatedValue();
            invalidate();
        });
        pressure.start();
    }

    @Override public boolean performClick() {
        if (action == null) return super.performClick();
        return action.isEnabled() && action.isShown() && action.performClick();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (action == null) return super.onTouchEvent(event);
        int type = event.getActionMasked();
        if (type == MotionEvent.ACTION_DOWN) {
            if (!isEnabled() || !action.isEnabled() || !action.isShown()) return false;
            tracking = true;
            dragging = false;
            startX = event.getX();
            startY = event.getY();
            startPosition = checked ? 1f : 0f;
            press(true);
            return true;
        }
        if (!tracking) return false;
        if (type == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || !isEnabled() || !action.isEnabled() || !action.isShown()) {
            cancelGesture();
            return true;
        }
        float dx = event.getX() - startX;
        float dy = event.getY() - startY;
        if (!dragging && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
            if (Math.abs(dy) >= Math.abs(dx)) {
                cancelGesture();
                return true;
            }
            dragging = true;
            if (animator != null) animator.cancel();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (dragging) {
            float direction = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1f : 1f;
            float travel = Math.max(1, getWidth() - getHeight());
            progress = Math.max(0f, Math.min(1f, startPosition + direction * dx / travel));
            invalidate();
        }
        if (type == MotionEvent.ACTION_UP) {
            boolean flip = !dragging || (progress >= 0.5f) != checked;
            boolean before = checked;
            clearTouch();
            press(false);
            if (flip) performClick();
            // The owner can reject a stale A/B row without accepting the new value.
            if (before == checked) moveToState();
        }
        return true;
    }

    private void clearTouch() {
        if (dragging && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        tracking = dragging = false;
    }

    private void cancelGesture() {
        clearTouch();
        press(false);
        moveToState();
    }

    private void settle() {
        if (animator != null) animator.cancel();
        if (pressure != null) pressure.cancel();
        animator = pressure = null;
        pressed = 0f;
        progress = checked ? 1f : 0f;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        clearTouch();
        settle();
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        float density = getResources().getDisplayMetrics().density;
        setMeasuredDimension(resolveSize(Math.round(48 * density), widthSpec),
                resolveSize(Math.round(27.25f * density), heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        float width = getWidth(), height = getHeight();
        float r = height / 2f;
        paint.setColor(blend(palette.trackOff, palette.trackOn, progress));
        rect.set(0, 0, width, height);
        canvas.drawRoundRect(rect, r, r, paint);
        float at = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1f - progress : progress;
        float radius = height * (0.405f + pressed * 0.012f);
        float center = r + (width - height) * at;
        // A gentle stretch toward the middle during a press, without crossing the track edge.
        float stretch = Math.min(height * 0.088f, Math.max(0f, width - height)) * pressed;
        float left = center - radius - stretch * at;
        float right = center + radius + stretch * (1f - at);
        rect.set(left, r - radius, right, r + radius);
        paint.setColor(0x16000000);
        canvas.drawRoundRect(left, rect.top + height * 0.025f, right, rect.bottom + height * 0.025f,
                radius, radius, paint);
        paint.setColor(palette.thumb);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    private static int blend(int from, int to, float amount) {
        return android.graphics.Color.argb(255,
                Math.round(((from >> 16) & 255) * (1 - amount) + ((to >> 16) & 255) * amount),
                Math.round(((from >> 8) & 255) * (1 - amount) + ((to >> 8) & 255) * amount),
                Math.round((from & 255) * (1 - amount) + (to & 255) * amount));
    }
}
