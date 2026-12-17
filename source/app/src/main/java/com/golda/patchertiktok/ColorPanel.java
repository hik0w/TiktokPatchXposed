package com.golda.patchertiktok;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * The accent picker: a saturation/brightness square above a hue strip. The square only spans
 * colors the settings screen accepts as an accent, so grey or near-black picks are impossible.
 */
final class ColorPanel extends View {
    interface Listener {
        /** {@code done} is true when the finger lifts. */
        void onColor(int rgb, boolean done);
    }

    /** Below these the settings palette treats a color as "no accent" (see {@link Palette#settings}). */
    static final float MIN_SATURATION = 0.3f;
    static final float MIN_VALUE = 0.42f;
    private final float density;
    private final float[] hsv = {0f, 1f, 1f};
    private final float[] hue = {0f, 1f, 1f};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF square = new RectF();
    private final RectF strip = new RectF();
    private final int corner;
    private LinearGradient saturation, brightness, hues;
    private Listener listener;
    /** 0 = nothing, 1 = square, 2 = hue strip. */
    private int dragging;

    ColorPanel(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        corner = Math.round(12 * density);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * density);
        ring.setColor(0xFFFFFFFF);
        setContentDescription(I18n.get(I18n.S.ACCENT_PICK));
    }

    void setListener(Listener listener) { this.listener = listener; }

    void setColor(int rgb) {
        Color.colorToHSV(0xFF000000 | rgb, hsv);
        hsv[1] = Math.max(MIN_SATURATION, hsv[1]);
        hsv[2] = Math.max(MIN_VALUE, hsv[2]);
        invalidate();
    }

    int color() { return Color.HSVToColor(hsv) & 0xFFFFFF; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = Math.round(width * 0.62f + 52 * density);
        setMeasuredDimension(width, height);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float knob = 11 * density;
        square.set(knob, knob, w - knob, w * 0.62f);
        float top = square.bottom + 20 * density;
        strip.set(knob, top, w - knob, top + 14 * density);
        // HSV at a fixed hue is white mixed into the hue, then dimmed toward black.
        // The two masks depend only on size. Dragging no longer rebuilds a bitmap.
        saturation = new LinearGradient(square.left, 0, square.right, 0,
                Color.argb(Math.round(255 * (1f - MIN_SATURATION)), 255, 255, 255),
                0x00FFFFFF, Shader.TileMode.CLAMP);
        brightness = new LinearGradient(0, square.top, 0, square.bottom, Color.TRANSPARENT,
                Color.argb(Math.round(255 * (1f - MIN_VALUE)), 0, 0, 0), Shader.TileMode.CLAMP);
        int[] colors = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED};
        hues = new LinearGradient(strip.left, 0, strip.right, 0, colors, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        hue[0] = hsv[0];
        int hueColor = Color.HSVToColor(hue);
        paint.setColor(hueColor);
        canvas.drawRoundRect(square, corner, corner, paint);
        paint.setShader(saturation);
        canvas.drawRoundRect(square, corner, corner, paint);
        paint.setShader(brightness);
        canvas.drawRoundRect(square, corner, corner, paint);

        paint.setShader(hues);
        float radius = strip.height() / 2f;
        canvas.drawRoundRect(strip, radius, radius, paint);
        paint.setShader(null);

        float x = square.left + (hsv[1] - MIN_SATURATION) / (1f - MIN_SATURATION) * square.width();
        float y = square.top + (1f - (hsv[2] - MIN_VALUE) / (1f - MIN_VALUE)) * square.height();
        knob(canvas, x, y, Color.HSVToColor(hsv));
        float hx = strip.left + hsv[0] / 360f * strip.width();
        knob(canvas, hx, strip.centerY(), hueColor);
    }

    private void knob(Canvas canvas, float x, float y, int fill) {
        float radius = 10 * density;
        paint.setColor(0x33000000);
        canvas.drawCircle(x, y, radius + 2 * density, paint);
        paint.setColor(fill);
        canvas.drawCircle(x, y, radius, paint);
        canvas.drawCircle(x, y, radius, ring);
    }

    @Override public boolean performClick() {
        super.performClick();
        if (listener != null) listener.onColor(color(), true);
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float slop = 16 * density;
                if (y <= square.bottom + slop / 2) dragging = 1;
                else if (y >= strip.top - slop) dragging = 2;
                else return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                // Fall through: a tap moves the knob too.
            case MotionEvent.ACTION_MOVE:
                if (dragging == 1) {
                    hsv[1] = MIN_SATURATION + clamp((x - square.left) / square.width()) * (1f - MIN_SATURATION);
                    hsv[2] = MIN_VALUE + (1f - clamp((y - square.top) / square.height())) * (1f - MIN_VALUE);
                } else if (dragging == 2) {
                    hsv[0] = clamp((x - strip.left) / strip.width()) * 359.9f;
                }
                invalidate();
                if (listener != null) listener.onColor(color(), false);
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging != 0) performClick();
                dragging = 0;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = 0;
                return true;
            default:
                return true;
        }
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
}
