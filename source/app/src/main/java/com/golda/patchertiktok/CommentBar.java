package com.golda.patchertiktok;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Attached to the current TikTok window, above the bottom tabs. */
@android.annotation.SuppressLint("ViewConstructor")
final class CommentBar extends LinearLayout {
    private static final String TAG = "com.golda.patchertiktok.commentProgress";
    private final TextView title, count, time;
    private final ImageView icon, arrow;
    private final ProgressBar gauge;
    private int tint;

    CommentBar(Activity host, Runnable open) {
        super(host);
        setTag(TAG);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(14), dp(10), dp(14), dp(6));
        setMinimumHeight(dp(56));
        setElevation(dp(6));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xF017181D);
        surface.setCornerRadius(dp(16));
        surface.setStroke(dp(1), 0x22FFFFFF);
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF), surface, null));
        setFocusable(true);
        setOnClickListener(Safe.click("comment progress", view -> open.run()));

        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        icon = new ImageView(host);
        row.addView(icon, new LayoutParams(dp(23), dp(23)));
        LinearLayout labels = new LinearLayout(host);
        labels.setOrientation(VERTICAL);
        labels.setPadding(dp(10), 0, dp(8), 0);
        title = label(14, 0xFFFFFFFF);
        title.setTypeface(Fonts.semibold(host));
        title.setMaxLines(2);
        labels.addView(title);
        LinearLayout summary = new LinearLayout(host);
        summary.setPadding(0, dp(2), 0, 0);
        count = label(12, 0xFFE0E1E5);
        time = label(12, 0xFFE0E1E5);
        time.setFontFeatureSettings("tnum");
        time.setTextDirection(TEXT_DIRECTION_LTR);
        summary.addView(count, new LayoutParams(0, -2, 1));
        summary.addView(time);
        labels.addView(summary);
        row.addView(labels, new LayoutParams(0, -2, 1));
        arrow = new ImageView(host);
        arrow.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, 0xFFCDCED2, dp(16)));
        row.addView(arrow, new LayoutParams(dp(16), dp(16)));
        addView(row, new LayoutParams(-1, -2));
        gauge = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        addView(gauge, new LayoutParams(-1, dp(10)));

        ViewGroup root = (ViewGroup) host.getWindow().getDecorView();
        View old = root.findViewWithTag(TAG);
        if (old instanceof CommentBar) ((CommentBar) old).remove();
        int width = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.min(dp(336), width - dp(24)),
                -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(64);
        root.addView(this, params);
    }

    private TextView label(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextColor(color);
        view.setTextSize(size);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    void update(String state, String amount, String elapsed, int percent, int color) {
        WindowInsets insets = getRootWindowInsets();
        if (insets != null) {
            int bottom = insets.getSystemWindowInsetBottom();
            boolean keyboard = Build.VERSION.SDK_INT >= 30 ? insets.isVisible(WindowInsets.Type.ime()) : bottom > dp(100);
            setVisibility(keyboard ? GONE : VISIBLE);
            if (!keyboard) setTranslationY(-bottom);
        }
        title.setText(state);
        count.setText(amount);
        time.setText(elapsed);
        setContentDescription(state + ", " + amount + ", " + elapsed);
        if (tint != color) {
            tint = color;
            icon.setImageDrawable(new Glyph(Glyph.Kind.COMMENT, tint, dp(23)));
        }
        progress(gauge, percent, color);
    }

    static void progress(ProgressBar bar, int percent, int color) {
        ColorStateList colors = ColorStateList.valueOf(color);
        if (!colors.equals(bar.getProgressTintList())) {
            bar.setProgressTintList(colors);
            bar.setIndeterminateTintList(colors);
            bar.setProgressBackgroundTintList(ColorStateList.valueOf((color & 0x00FFFFFF) | 0x77000000));
        }
        bar.setIndeterminate(percent < 0);
        if (percent >= 0) bar.setProgress(percent);
    }

    void result(String message, String folder, Glyph.Kind mark, int color) {
        setVisibility(VISIBLE);
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        setContentDescription(message + ", " + folder);
        title.setText(message);
        count.setText(folder);
        count.setMaxLines(2);
        time.setVisibility(GONE);
        gauge.setVisibility(GONE);
        setPadding(dp(14), dp(11), dp(14), dp(11));
        icon.setImageDrawable(new Glyph(mark, color, dp(23)));
        arrow.setImageDrawable(new Glyph(Glyph.Kind.CLOSE, 0xFFCDCED2, dp(16)));
        setOnClickListener(Safe.click("comment result", view -> remove()));
        postDelayed(Safe.run("comment result", this::remove), 5000);
    }

    void remove() {
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
