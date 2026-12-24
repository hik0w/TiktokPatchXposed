package com.golda.patchertiktok;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import java.util.Calendar;

/** Order, search and first day for one of the user's own lists. A choice applies at once and closes the sheet. */
final class ListOrderSheet implements DownloadSheet.Panel {
    private final Activity activity;
    private final ListOrder.Kind kind;
    private final boolean search;
    private Palette palette;
    private Runnable close;
    private EditText words;

    private ListOrderSheet(Activity activity, ListOrder.Kind kind, boolean search) {
        this.activity = activity;
        this.kind = kind;
        this.search = search;
    }

    /** {@code search}: with the keyboard open. */
    static void show(Activity activity, ListOrder.Kind kind, boolean search) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        DownloadSheet.showPanel(activity, new ListOrderSheet(activity, kind, search));
    }

    @Override public View build(LinearLayout sheet, Palette colors, Runnable leave) {
        palette = colors;
        close = leave;
        FrameLayout top = new FrameLayout(activity);
        TextView title = text(I18n.get(kind.title), 17, Fonts.bold(activity), palette.textPrimary);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(56), dp(6), dp(56), dp(6));
        title.setMinHeight(dp(48));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        top.addView(title, new FrameLayout.LayoutParams(-1, -2));
        ImageView dismiss = icon(Glyph.Kind.CLOSE, 22, palette.textPrimary);
        dismiss.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        dismiss.setContentDescription(I18n.get(S.CLOSE_PANEL));
        dismiss.setBackground(press());
        dismiss.setOnClickListener(Safe.click("list order", view -> close()));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL);
        corner.setMarginEnd(dp(7));
        top.addView(dismiss, corner);
        sheet.addView(top, new LinearLayout.LayoutParams(-1, -2));

        sheet.addView(searchField(), fieldParams());
        for (int order = 0; order < ListOrder.ORDERS.length; order++) sheet.addView(orderRow(order));
        // A shuffled list has no beginning, and reposts come without times.
        if (kind.order() != OrderedList.SHUFFLE && ListOrder.dated(kind)) sheet.addView(dateRow());
        return null;
    }

    private View orderRow(int order) {
        String name = I18n.get(ListOrder.ORDERS[order]);
        boolean chosen = kind.order() == order;
        TextView row = text(name, 16, Fonts.semibold(activity), palette.textPrimary);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(52));
        row.setPaddingRelative(dp(20), dp(8), dp(20), dp(8));
        row.setBackground(press());
        row.setCompoundDrawablePadding(dp(12));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, mark(chosen), null);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(chosen);
            }
        });
        row.setOnClickListener(Safe.click("list order", view -> {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            // A shuffle that is chosen again is dealt anew.
            boolean again = chosen && order != OrderedList.SHUFFLE && typed().equals(kind.words);
            Prefs.setNumber(kind.key, order);
            kind.words = typed();
            close();
            if (!again) ListOrder.changed(kind);
        }));
        return row;
    }

    private View searchField() {
        LinearLayout field = new LinearLayout(activity);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPaddingRelative(dp(12), 0, dp(4), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(palette.field);
        shape.setCornerRadius(dp(12));
        field.setBackground(shape);
        field.addView(icon(Glyph.Kind.SEARCH, 18, palette.textSecondary), new LinearLayout.LayoutParams(dp(18), dp(18)));
        words = new EditText(activity);
        words.setBackground(null);
        words.setSingleLine(true);
        words.setTextSize(15);
        words.setTypeface(Fonts.regular(activity));
        words.setTextColor(palette.textPrimary);
        words.setHintTextColor(palette.textTertiary);
        words.setHint(I18n.get(S.LIST_SEARCH));
        words.setText(kind.words);
        words.setSelection(words.length());
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        words.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        words.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        words.setPaddingRelative(dp(10), 0, dp(8), 0);
        words.setOnEditorActionListener((view, action, event) -> {
            if (event != null && event.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
            Safe.run("list order", () -> look(typed())).run();
            return true;
        });
        field.addView(words, new LinearLayout.LayoutParams(0, dp(46), 1));
        if (!kind.words.isEmpty()) {
            ImageView clear = icon(Glyph.Kind.CLOSE, 16, palette.textSecondary);
            clear.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            clear.setContentDescription(I18n.get(S.SEARCH_CLEAR));
            clear.setOnClickListener(Safe.click("list order", view -> look("")));
            field.addView(clear, new LinearLayout.LayoutParams(dp(44), dp(46)));
        }
        if (search) words.postDelayed(Safe.run("list order", () -> {
            if (!words.isAttachedToWindow()) return;
            words.requestFocus();
            InputMethodManager keyboard = activity.getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.showSoftInput(words, InputMethodManager.SHOW_IMPLICIT);
        }), 280L);
        return field;
    }

    private LinearLayout.LayoutParams fieldParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(16), dp(4), dp(16), dp(6));
        return params;
    }

    private String typed() { return words.getText().toString().trim(); }

    private void look(String wanted) {
        boolean same = wanted.equals(kind.words);
        kind.words = wanted;
        close();
        if (!same) ListOrder.changed(kind);
    }

    private View dateRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPaddingRelative(dp(20), dp(8), dp(20), dp(8));
        row.setBackground(press());
        TextView name = text(I18n.get(S.LIST_FROM), 16, Fonts.semibold(activity), palette.textPrimary);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (kind.fromMs != 0) {
            TextView day = text(ListOrderBar.date(kind.fromMs), 15, Fonts.regular(activity), palette.textSecondary);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMargins(dp(8), 0, dp(8), 0);
            row.addView(day, params);
        }
        row.addView(icon(Glyph.Kind.CALENDAR, 20, palette.textSecondary), new LinearLayout.LayoutParams(dp(22), dp(22)));
        row.setOnClickListener(Safe.click("list order", view -> pickDate()));
        return row;
    }

    /** Offers the day a year ago when none is chosen yet: a look back is what this is for. */
    private void pickDate() {
        Calendar day = Calendar.getInstance();
        long now = day.getTimeInMillis();
        if (kind.fromMs != 0) day.setTimeInMillis(kind.fromMs);
        else day.add(Calendar.YEAR, -1);
        String typed = typed();
        DatePickerDialog dialog = new DatePickerDialog(activity, palette.dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
                (picker, year, month, date) -> Safe.run("list order", () -> {
                    Calendar start = Calendar.getInstance();
                    start.clear();
                    start.set(year, month, date);
                    kind.fromMs = start.getTimeInMillis();
                    kind.words = typed;
                    ListOrder.changed(kind);
                }).run(), day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH));
        dialog.getDatePicker().setMaxDate(now);
        // Its content has a width of its own, smaller than the dialog on some phones.
        View content = dialog.getDatePicker().getChildAt(0);
        if (content != null) {
            content.getLayoutParams().width = FrameLayout.LayoutParams.MATCH_PARENT;
            content.requestLayout();
        }
        close();
        dialog.show();
    }

    private void close() {
        InputMethodManager keyboard = activity.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(words.getWindowToken(), 0);
        close.run();
    }

    private Drawable mark(boolean chosen) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setSize(dp(22), dp(22));
        if (!chosen) {
            circle.setStroke(dp(1.5f), palette.dark ? 0xFF707275 : 0xFFB7B8BE);
            return circle;
        }
        circle.setColor(palette.accent);
        LayerDrawable mark = new LayerDrawable(new Drawable[]{circle, new Glyph(Glyph.Kind.CHECK, Color.WHITE, dp(16))});
        mark.setLayerInset(1, dp(3), dp(3), dp(3), dp(3));
        return mark;
    }

    private TextView text(String value, int size, Typeface face, int color) {
        TextView label = new TextView(activity);
        label.setText(value);
        label.setTextSize(size);
        label.setTypeface(face);
        label.setTextColor(color);
        return label;
    }

    private ImageView icon(Glyph.Kind glyph, int size, int color) {
        ImageView icon = new ImageView(activity);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setImageDrawable(new Glyph(glyph, color, dp(size)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private Drawable press() {
        return new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, new ColorDrawable(Color.WHITE));
    }

    private int dp(float value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
}
