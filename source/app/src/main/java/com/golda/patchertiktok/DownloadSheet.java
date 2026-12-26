package com.golda.patchertiktok;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import java.util.List;

/** The quality picker: a sheet that slides up from the bottom in the module's own colors. */
final class DownloadSheet {
    static final class Row {
        final String title;
        final String detail;
        final Glyph.Kind icon;
        final int tile;
        final boolean best;
        /** A download arrow at the end; off for rows that are not downloads. */
        boolean arrow = true;
        android.graphics.drawable.Drawable image;

        Row(String title, String detail, Glyph.Kind icon, int tile, boolean best) {
            this.title = title;
            this.detail = detail;
            this.icon = icon;
            this.tile = tile;
            this.best = best;
        }
    }

    interface Pick { void picked(int index); }

    static final int VIDEO_TILE = 0xFF20D5EC;
    static final int AUDIO_TILE = 0xFF8C6CF5;
    static final int PHOTO_TILE = 0xFFFF9F1A;
    static final int APP_TILE = 0xFF8A8B91;

    private final Activity activity;
    private final Palette palette;
    private final Dialog dialog;
    private final LinearLayout sheet;
    private boolean closing;
    private View scroll;
    private final boolean animate;

    private DownloadSheet(Activity activity) {
        this.activity = activity;
        android.app.ActivityManager memory = activity.getSystemService(android.app.ActivityManager.class);
        android.os.PowerManager power = activity.getSystemService(android.os.PowerManager.class);
        animate = android.animation.ValueAnimator.areAnimatorsEnabled()
                && (memory == null || !memory.isLowRamDevice()) && (power == null || !power.isPowerSaveMode());
        int night = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        palette = Palette.of(night != Configuration.UI_MODE_NIGHT_NO);
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet = new DragSheet();
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(0, dp(8), 0, dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setColor(palette.dark ? 0xFF1A1A1A : palette.card);
        float radius = dp(20);
        background.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(background);
    }

    /** Shows the sheet; {@code dismissed} runs once when it closes, after {@code pick} if a row was chosen. */
    static void show(Activity activity, String heading, String subheading, List<Row> rows, Pick pick, Runnable dismissed) {
        new DownloadSheet(activity).open(heading, subheading, rows, pick, dismissed, Mode.DEFAULT, null);
    }

    static void showFacts(Activity activity, List<Row> rows, Pick pick, Runnable dismissed) {
        new DownloadSheet(activity).open(I18n.get(I18n.S.VIDEO_INFO), I18n.get(I18n.S.RI_TAP_COPY),
                rows, pick, dismissed, Mode.FACTS, null);
    }

    static void showText(Activity activity, String title, String text, List<Row> rows, Pick pick) {
        new DownloadSheet(activity).open(title, null, rows, pick, null, Mode.TEXT, text);
    }

    private enum Mode { DEFAULT, FACTS, TEXT }

    private void open(String heading, String subheading, List<Row> rows, Pick pick, Runnable dismissed,
            Mode mode, String body) {
        boolean facts = mode == Mode.FACTS;
        boolean textActions = mode == Mode.TEXT;
        header(heading, subheading, facts, textActions);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(6), 0, dp(4));
        if (textActions && body != null) {
            TextView selection = text(body, 16, palette.textPrimary, false);
            selection.setSingleLine(false);
            selection.setTextIsSelectable(true);
            selection.setTypeface(Fonts.regular(activity));
            selection.setPadding(dp(20), dp(12), dp(20), dp(16));
            selection.setLineSpacing(dp(2), 1f);
            list.addView(selection, new LinearLayout.LayoutParams(-1, -2));
        }
        for (int index = 0; index < rows.size(); index++) {
            int chosen = index;
            Row item = rows.get(index);
            View row = facts ? factRow(item) : textActions ? textAction(item) : row(item);
            row.setOnClickListener(Safe.click("download sheet", view -> {
                if (closing) return;
                pick.picked(chosen);
                close();
            }));
            list.addView(row);
        }
        content(list, facts);
        button(facts || textActions ? I18n.get(S.CLOSE_PANEL) : activity.getString(android.R.string.cancel), null);
        present(dismissed);
    }

    private void header(String heading, String subheading, boolean facts, boolean textActions) {
        View handle = new View(activity);
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(palette.dark ? 0xFF4A4A4A : 0xFFD6D6D8);
        bar.setCornerRadius(dp(2));
        handle.setBackground(bar);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(36), dp(4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = dp(10);
        sheet.addView(handle, handleParams);

        TextView title = text(heading, 16, palette.textPrimary, true);
        title.setPadding(dp(20), 0, dp(20), 0);
        title.setSingleLine(false);
        if (facts || textActions) {
            title.setGravity(Gravity.CENTER);
            title.setTypeface(Fonts.bold(activity));
            title.setTextSize(17);
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        sheet.addView(title);
        if (!TextUtils.isEmpty(subheading)) {
            TextView sub = text(subheading, 12, palette.textSecondary, false);
            sub.setPadding(dp(20), dp(2), dp(20), 0);
            if (facts) {
                sub.setSingleLine(false);
                sub.setGravity(Gravity.CENTER);
                sub.setTextSize(13);
            }
            sheet.addView(sub);
        }
    }

    private void content(LinearLayout list, boolean facts) {
        ScrollView content = new ScrollView(activity) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = (int) (getResources().getDisplayMetrics().heightPixels * (facts ? 0.65f : 0.55f));
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
                    limit = Math.min(limit, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        content.setVerticalScrollBarEnabled(false);
        content.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content.addView(list);
        scroll = content;
        // Let the list shrink to keep all footer buttons reachable in landscape and at large font sizes.
        sheet.addView(content, new LinearLayout.LayoutParams(-1, -2, 1f));
    }

    private TextView button(String title, Runnable action) {
        TextView button = text(title, 15, palette.textPrimary, true);
        if (action != null) {
            button.setTextColor(palette.dark ? 0xFFFF708F : 0xFFC31540);
            button.setSingleLine(false);
            button.setPadding(dp(12), dp(8), dp(12), dp(8));
        }
        button.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(palette.field);
        pill.setCornerRadius(dp(12));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), pill, null));
        button.setOnClickListener(Safe.click("download sheet", view -> {
            if (closing) return;
            if (action != null) action.run();
            close();
        }));
        button.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.setMargins(dp(16), dp(4), dp(16), 0);
        sheet.addView(button, buttonParams);
        return button;
    }

    /** Live counts in the same draggable sheet as video info, with non-interactive rows. */
    static final class Progress {
        final Dialog dialog;
        final TextView comments, replies, total, files, rate, elapsed, status, stop;
        final ProgressBar gauge;

        Progress(Activity activity, String author, Runnable onStop) {
            DownloadSheet modal = new DownloadSheet(activity);
            dialog = modal.dialog;
            modal.header(I18n.get(S.DL_COMMENTS), author, true, false);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            int pad = modal.dp(20);
            int gap = modal.dp(8);
            status = modal.text("", 14, modal.palette.textPrimary, true);
            status.setGravity(Gravity.CENTER);
            status.setSingleLine(false);
            status.setPadding(pad, gap, pad, 0);
            list.addView(status);
            gauge = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            LinearLayout.LayoutParams track = new LinearLayout.LayoutParams(-1, modal.dp(12));
            track.setMargins(pad, gap, pad, 0);
            list.addView(gauge, track);
            comments = modal.stat(list, S.VIDEO_COMMENTS);
            replies = modal.stat(list, S.DL_REPLIES);
            total = modal.stat(list, S.DL_TOTAL);
            files = modal.stat(list, S.DL_FILES);
            rate = modal.stat(list, S.DL_RATE);
            elapsed = modal.stat(list, S.DL_ELAPSED);
            modal.content(list, true);
            stop = modal.button(I18n.get(S.DL_COMMENTS_STOP), onStop);
            modal.button(I18n.get(S.DL_MINIMIZE), null);
            modal.present(null);
        }
    }

    private TextView stat(LinearLayout list, S label) {
        TextView value = text("", 15, palette.textPrimary, true);
        list.addView(factRow(I18n.get(label), value));
        return value;
    }

    static void showPhotos(Activity activity, PhotoPicker picker) {
        DownloadSheet modal = new DownloadSheet(activity);
        modal.scroll = picker.build(modal.sheet, modal.palette, modal::close);
        modal.present(picker::dismissed);
    }

    private void present(Runnable dismissed) {
        dialog.setContentView(sheet);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnKeyListener((window, code, event) -> {
            if (code != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) close();
            return true;
        });
        dialog.setOnDismissListener(window -> { if (dismissed != null) dismissed.run(); });
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.BOTTOM);
            window.setWindowAnimations(0);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.55f);
        }
        if (animate) sheet.setAlpha(0f);
        dialog.show();
        if (animate) sheet.post(Safe.run("download sheet", () -> {
            if (closing || !dialog.isShowing()) return;
            sheet.setTranslationY(sheet.getHeight());
            sheet.setAlpha(1f);
            sheet.animate().translationY(0).setDuration(260)
                    .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.25f, 1f)).start();
        }));
    }

    private View textAction(Row item) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(20), dp(9), dp(20), dp(9));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null,
                new ColorDrawable(0xFFFFFFFF)));
        int size = dp(20);
        ImageView icon = HostIcons.create(activity, item.detail != null ? "link_fill" : "doc_on_doc_fill", size, palette.icon);
        if (icon == null) {
            icon = new ImageView(activity);
            icon.setImageDrawable(new Glyph(item.icon, palette.icon, size));
        }
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(size, size);
        iconParams.setMarginEnd(dp(12));
        row.addView(icon, iconParams);
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(item.title, 15, palette.textPrimary, true);
        title.setSingleLine(false);
        title.setTypeface(Fonts.semibold(activity));
        labels.addView(title);
        if (item.detail != null) {
            TextView url = text(item.detail, 13, palette.textSecondary, false);
            url.setTextDirection(View.TEXT_DIRECTION_LTR);
            url.setSingleLine(false);
            url.setMaxLines(3);
            url.setEllipsize(TextUtils.TruncateAt.END);
            url.setPadding(0, dp(2), 0, 0);
            labels.addView(url);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    /** A plain two-column row for local metadata, without a download action or a coloured tile. */
    private View factRow(Row item) {
        TextView value = text(item.detail, 15, palette.textPrimary, true);
        if (item.image != null) {
            value.setCompoundDrawablesRelativeWithIntrinsicBounds(item.image, null, null, null);
            value.setCompoundDrawablePadding(dp(6));
        }
        View row = factRow(item.title, value);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null,
                new ColorDrawable(0xFFFFFFFF)));
        return row;
    }

    private View factRow(String title, TextView value) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(20), dp(7), dp(20), dp(7));
        TextView name = text(title, 15, palette.textSecondary, false);
        name.setSingleLine(false);
        value.setSingleLine(false);
        name.setTypeface(Fonts.regular(activity));
        value.setTypeface(Fonts.semibold(activity));
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        // Keep a short value against the trailing edge. Let long dates and large type wrap.
        int width = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
        if (activity.getResources().getConfiguration().fontScale > 1.25f || width < dp(280)) {
            row.setOrientation(LinearLayout.VERTICAL);
            value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.addView(name, new LinearLayout.LayoutParams(-1, -2));
            row.addView(value, new LinearLayout.LayoutParams(-1, -2));
        } else {
            value.setMaxWidth(Math.max(dp(112), Math.round(width * 0.58f)));
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1f);
            left.setMarginEnd(dp(12));
            row.addView(name, left);
            row.addView(value, new LinearLayout.LayoutParams(-2, -2));
        }
        return row;
    }

    private View row(Row item) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(20), dp(6), dp(16), dp(6));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, new ColorDrawable(0xFFFFFFFF)));

        ImageView tile = new ImageView(activity);
        GradientDrawable square = new GradientDrawable();
        square.setColor(item.tile);
        square.setCornerRadius(dp(10));
        tile.setBackground(square);
        tile.setScaleType(ImageView.ScaleType.CENTER);
        tile.setImageDrawable(item.image != null ? item.image : new Glyph(item.icon, 0xFFFFFFFF, dp(18)));
        LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        tileParams.setMarginEnd(dp(12));
        row.addView(tile, tileParams);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(text(item.title, 15, palette.textPrimary, true));
        if (item.best) {
            TextView badge = text(I18n.get(I18n.S.DL_BEST), 11, 0xFFFFFFFF, true);
            GradientDrawable chip = new GradientDrawable();
            chip.setColor(palette.accent);
            chip.setCornerRadius(dp(8));
            badge.setBackground(chip);
            badge.setPadding(dp(7), dp(2), dp(7), dp(2));
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-2, -2);
            badgeParams.setMarginStart(dp(8));
            line.addView(badge, badgeParams);
        }
        texts.addView(line);
        if (!TextUtils.isEmpty(item.detail)) {
            TextView detail = text(item.detail, 12, palette.textSecondary, false);
            detail.setPadding(0, dp(1), 0, 0);
            texts.addView(detail);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        if (item.arrow) {
            ImageView arrow = new ImageView(activity);
            arrow.setImageDrawable(new Glyph(Glyph.Kind.DOWNLOAD, palette.chevron, dp(18)));
            row.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(22)));
        }
        return row;
    }

    private void close() {
        if (closing) return;
        closing = true;
        sheet.animate().cancel();
        if (!animate) {
            dialog.dismiss();
            return;
        }
        sheet.animate().translationY(sheet.getHeight()).setStartDelay(0).setDuration(200)
                .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                .withEndAction(() -> {
                    try {
                        dialog.dismiss();
                    } catch (RuntimeException ignored) {
                        // The activity went away while the sheet was closing.
                    }
                }).start();
    }

    /** Follows the finger when dragged down; a long or quick drag closes it, a short one springs back. */
    private final class DragSheet extends LinearLayout {
        private final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        private float startY;
        private boolean dragging;
        private boolean fromScrolledContent;
        private VelocityTracker velocity;

        DragSheet() { super(activity); }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY = event.getRawY();
                    dragging = false;
                    fromScrolledContent = scroll != null && scroll.canScrollVertically(-1)
                            && event.getY() >= scroll.getTop() && event.getY() < scroll.getBottom();
                    track(event);
                    break;
                case MotionEvent.ACTION_MOVE:
                    track(event);
                    if (!closing && !fromScrolledContent && event.getRawY() - startY > slop) {
                        dragging = true;
                        startY = event.getRawY();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    recycleTracker();
                    break;
                default:
                    break;
            }
            return false;
        }

        @Override public boolean performClick() {
            return super.performClick();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            track(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY = event.getRawY();
                    dragging = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) setTranslationY(Math.max(0, event.getRawY() - startY));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float speed = 0;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000);
                        speed = velocity.getYVelocity();
                        recycleTracker();
                    }
                    dragging = false;
                    boolean up = event.getActionMasked() == MotionEvent.ACTION_UP;
                    if (up && Math.abs(event.getRawY() - startY) <= slop && getTranslationY() == 0) performClick();
                    if (up && (getTranslationY() > getHeight() * 0.25f || (speed > 1200 && getTranslationY() > 0))) {
                        close();
                    } else if (!animate) {
                        setTranslationY(0);
                    } else {
                        animate().translationY(0).setStartDelay(0).setDuration(180)
                                .setInterpolator(new DecelerateInterpolator()).start();
                    }
                    return true;
                default:
                    return true;
            }
        }

        @Override protected void onDetachedFromWindow() {
            recycleTracker();
            super.onDetachedFromWindow();
        }

        private void recycleTracker() {
            if (velocity != null) velocity.recycle();
            velocity = null;
        }

        private void track(MotionEvent event) {
            if (velocity == null) velocity = VelocityTracker.obtain();
            MotionEvent raw = MotionEvent.obtain(event);
            raw.setLocation(event.getRawX(), event.getRawY());
            velocity.addMovement(raw);
            raw.recycle();
        }
    }

    private TextView text(String value, float sp, int color, boolean medium) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        if (medium) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
