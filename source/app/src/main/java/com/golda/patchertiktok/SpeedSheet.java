package com.golda.patchertiktok;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.golda.patchertiktok.I18n.S;

import java.util.Locale;

/** The list edits TikTok's speed choices. A single custom value has its own small numeric editor. */
final class SpeedSheet extends LinearLayout {
    private final Palette palette;
    private final Locale locale;
    private final SpeedInput speeds;
    private final TextView title, add, reset;
    private final int inlineActionWidth;
    private final ImageView dismiss;
    private final ListView list;
    private final Rows rows = new Rows();
    private final LinearLayout actions;
    private LinearLayout editor;
    private EditText number;

    SpeedSheet(Context context, Palette palette, Locale locale, Runnable close) {
        super(context);
        this.palette = palette;
        this.locale = locale;
        speeds = new SpeedInput(Prefs.text(Prefs.SPEEDS), Prefs.on(Prefs.SPEED_3X));
        setOrientation(VERTICAL);
        FrameLayout top = new FrameLayout(context);
        title = text(I18n.get(S.SPEEDS), 17, Fonts.bold(context), palette.textPrimary);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(56), dp(6), dp(56), dp(6));
        title.setMinHeight(dp(48));
        top.addView(title, new FrameLayout.LayoutParams(-1, -2));
        dismiss = new ImageView(context);
        // Keep the 24dp artwork centered inside a larger, independently sized touch target.
        dismiss.setScaleType(ImageView.ScaleType.CENTER);
        dismiss.setImageDrawable(new Glyph(Glyph.Kind.CLOSE, palette.textPrimary, dp(24)));
        dismiss.setContentDescription(I18n.get(S.CLOSE_PANEL));
        dismiss.setBackground(press());
        dismiss.setOnClickListener(Safe.click("close speeds", v -> {
            if (editing()) showChoices();
            else close.run();
        }));
        FrameLayout.LayoutParams target = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL);
        target.setMarginEnd(dp(7));
        top.addView(dismiss, target);
        addView(top, new LayoutParams(-1, -2));
        divider();

        list = new ListView(context) {
            @Override protected void onMeasure(int width, int height) {
                // A weighted second pass already accounts for the real, font-scaled row height.
                if (MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) {
                    super.onMeasure(width, height);
                    return;
                }
                int screen = getResources().getDisplayMetrics().heightPixels;
                int available = Math.min(screen * 3 / 5, screen - dp(176));
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED) {
                    available = Math.min(available, MeasureSpec.getSize(height));
                }
                int limit = available < dp(48) ? Math.max(0, available) : (available / dp(48)) * dp(48);
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setDivider(null);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, position, id) -> Safe.run("select speed", () -> {
            if (position < 0 || position >= rows.getCount()) return;
            if (!speeds.toggle(rows.getItem(position))) {
                Toast.makeText(context, I18n.get(S.SPEED_KEEP_ONE), Toast.LENGTH_SHORT).show();
                return;
            }
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            save();
        }).run());
        // Let the scrolling area yield space to the title and actions at large font scales.
        addView(list, new LayoutParams(-1, -2, 1));

        actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPaddingRelative(dp(8), dp(2), dp(8), 0);
        add = action(I18n.get(S.SPEED_ADD), palette.textPrimary);
        add.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        add.setCompoundDrawablesRelativeWithIntrinsicBounds(new Glyph(Glyph.Kind.PLUS, palette.textPrimary,
                dp(20)), null, null, null);
        add.setCompoundDrawablePadding(dp(10));
        add.setOnClickListener(Safe.click("new speed", v -> showEditor()));
        actions.addView(add, new LayoutParams(0, -2, 1));
        reset = action(I18n.get(S.SPEED_RESET), palette.textSecondary);
        reset.setOnClickListener(Safe.click("reset speeds", v -> {
            speeds.reset();
            save();
            list.setSelection(0);
        }));
        actions.addView(reset, new LayoutParams(-2, -2));
        inlineActionWidth = actions.getPaddingStart() + actions.getPaddingEnd()
                + actionWidth(add) + actionWidth(reset);
        divider();
        addView(actions, new LayoutParams(-1, -2));
        updateReset();
    }

    private static int actionWidth(TextView label) {
        return label.getCompoundPaddingStart() + label.getCompoundPaddingEnd()
                + (int) Math.ceil(label.getPaint().measureText(label.getText().toString()));
    }

    @Override protected void onMeasure(int width, int height) {
        // A fixed split can strand the last letter of Reset on its own line.
        boolean stack = MeasureSpec.getMode(width) != MeasureSpec.UNSPECIFIED
                && MeasureSpec.getSize(width) < inlineActionWidth;
        if (stack != (actions.getOrientation() == VERTICAL)) {
            actions.setOrientation(stack ? VERTICAL : HORIZONTAL);
            actions.setGravity(stack ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            LayoutParams params = (LayoutParams) add.getLayoutParams();
            params.width = stack ? LayoutParams.WRAP_CONTENT : 0;
            params.weight = stack ? 0 : 1;
        }
        super.onMeasure(width, height);
    }

    private void save() {
        Prefs.setText(Prefs.SPEEDS, speeds.stored());
        rows.notifyDataSetChanged();
        updateReset();
    }

    private void updateReset() {
        reset.setEnabled(!speeds.isNative());
        reset.setAlpha(speeds.isNative() ? 0.48f : 1f);
    }

    private void divider() {
        View divider = new View(getContext());
        divider.setBackgroundColor(palette.hairline);
        addView(divider, new LayoutParams(-1, Math.max(1, dp(0.5f))));
    }

    private TextView text(String value, int size, Typeface face, int color) {
        TextView label = new TextView(getContext());
        label.setText(value);
        label.setTextSize(size);
        label.setTypeface(face);
        label.setTextColor(color);
        return label;
    }

    private TextView action(String value, int color) {
        TextView label = text(value, 16, Fonts.semibold(getContext()), color);
        label.setMinHeight(dp(52));
        label.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        label.setGravity(Gravity.CENTER);
        label.setBackground(press());
        return label;
    }

    private Drawable press() {
        return new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, new ColorDrawable(Color.WHITE));
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return speeds.options.size(); }
        @Override public Float getItem(int position) { return speeds.options.get(position); }
        @Override public long getItemId(int position) { return Float.floatToIntBits(getItem(position)); }
        @Override public boolean hasStableIds() { return true; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            SpeedRow row = recycled == null ? new SpeedRow() : (SpeedRow) recycled;
            float speed = getItem(position);
            boolean selected = speeds.checked(speed);
            String value = SpeedInput.label(speed, locale);
            if (speed == 1f) {
                SpannableString normal = new SpannableString(value + "   " + I18n.get(S.SPEED_NORMAL));
                normal.setSpan(new ForegroundColorSpan(palette.textSecondary), value.length(), normal.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                normal.setSpan(new RelativeSizeSpan(0.85f), value.length(), normal.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setText(normal);
            } else row.setText(value);
            row.setChecked(selected);
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, selected ? row.on : row.off, null);
            return row;
        }
    }

    private final class SpeedRow extends CheckedTextView {
        final Drawable on = mark(true), off = mark(false);

        SpeedRow() {
            super(SpeedSheet.this.getContext(), null, 0);
            setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            setTypeface(Fonts.semibold(getContext()));
            setTextSize(17);
            setTextColor(palette.textPrimary);
            setPaddingRelative(dp(20), dp(10), dp(20), dp(10));
            setMinHeight(dp(48));
            setCompoundDrawablePadding(dp(12));
            setBackground(press());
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
            int ink = Color.luminance(palette.accent) > 0.55f ? Color.BLACK : Color.WHITE;
            LayerDrawable mark = new LayerDrawable(new Drawable[]{circle, new Glyph(Glyph.Kind.CHECK, ink, dp(16))});
            mark.setLayerInset(1, dp(3), dp(3), dp(3), dp(3));
            return mark;
        }
    }

    boolean editing() { return editor != null && editor.getVisibility() == VISIBLE; }

    private void showEditor() {
        if (editor == null) createEditor();
        title.setText(I18n.get(S.SPEED_ADD));
        dismiss.setContentDescription(I18n.get(S.BACK));
        list.setVisibility(GONE);
        actions.setVisibility(GONE);
        editor.setVisibility(VISIBLE);
        number.setText("");
        number.requestFocus();
        number.post(Safe.run("speed keyboard", () -> {
            if (!isAttachedToWindow() || !editing()) return;
            InputMethodManager keyboard = getContext().getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.showSoftInput(number, InputMethodManager.SHOW_IMPLICIT);
        }));
    }

    private void createEditor() {
        Context context = getContext();
        editor = new LinearLayout(context);
        editor.setOrientation(VERTICAL);
        editor.setPadding(dp(20), dp(12), dp(20), dp(4));
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        number = new EditText(context);
        number.setBackground(null);
        number.setSingleLine(true);
        number.setTextSize(26);
        number.setTypeface(Fonts.semibold(context));
        number.setTextColor(palette.textPrimary);
        number.setHintTextColor(palette.textTertiary);
        number.setHint(SpeedInput.localize("1.75", locale));
        number.setKeyListener(DigitsKeyListener.getInstance("0123456789.,٠١٢٣٤٥٦٧٨٩٫۰۱۲۳۴۵۶۷۸۹０１２３４５６７８９，．"));
        number.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        number.setImeOptions(EditorInfo.IME_ACTION_DONE);
        number.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});
        number.setMinHeight(dp(52));
        number.setPadding(0, 0, 0, 0);
        number.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        number.setContentDescription(I18n.get(S.SPEED_ADD));
        line.addView(number, new LayoutParams(0, -2, 1));
        TextView add = action(I18n.get(S.SPEED_CONFIRM), palette.accent);
        add.setMaxWidth(getResources().getDisplayMetrics().widthPixels / 2);
        line.addView(add, new LayoutParams(-2, -2));
        editor.addView(line, new LayoutParams(-1, -2));
        String range = String.format(locale, I18n.get(S.SPEEDS_FOOTER),
                SpeedInput.label(0.25f, locale), SpeedInput.label(3f, locale));
        TextView note = text(range, 14, Fonts.regular(context), palette.textSecondary);
        note.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        note.setPadding(0, dp(4), 0, dp(12));
        editor.addView(note, new LayoutParams(-1, -2));
        addView(editor, new LayoutParams(-1, -2));
        number.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                float value = SpeedInput.single(s.toString());
                boolean duplicate = speeds.checked(value);
                boolean valid = Float.isFinite(value) && !duplicate;
                note.setText(duplicate ? I18n.get(S.SPEED_DUPLICATE) : range);
                add.setEnabled(valid);
                add.setAlpha(valid ? 1f : 0.45f);
            }
        });
        add.setOnClickListener(Safe.click("add speed", v -> {
            float value = SpeedInput.single(number.getText().toString());
            if (!speeds.add(value)) return;
            save();
            showChoices();
            list.setSelection(Math.max(0, speeds.options.indexOf(value) - 2));
        }));
        number.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            if (add.isEnabled()) add.performClick();
            return true;
        });
    }

    private void showChoices() {
        InputMethodManager keyboard = getContext().getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(number.getWindowToken(), 0);
        number.clearFocus();
        editor.setVisibility(GONE);
        title.setText(I18n.get(S.SPEEDS));
        dismiss.setContentDescription(I18n.get(S.CLOSE_PANEL));
        list.setVisibility(VISIBLE);
        actions.setVisibility(VISIBLE);
    }
}
