package com.golda.patchertiktok;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Only rows in the viewport own views. Editing and changing a flag have separate touch targets. */
final class AbCatalogUi extends BaseAdapter {
    private final Context context;
    private final Palette palette;
    private final Consumer<AbFlagSearch.Hit> edit;
    private final Consumer<String> copy;
    private final Predicate<AbFlagSearch.Hit> quick;
    private Set<String> pins = Collections.emptySet();
    private int scope;
    private List<AbFlagSearch.Hit> hits = Collections.emptyList();

    AbCatalogUi(Context context, Palette palette, Consumer<AbFlagSearch.Hit> edit, Consumer<String> copy,
                Predicate<AbFlagSearch.Hit> quick) {
        this.context = context;
        this.palette = palette;
        this.edit = edit;
        this.copy = copy;
        this.quick = quick;
    }

    void submit(List<AbFlagSearch.Hit> next, int selected, Set<String> pinned) {
        scope = selected;
        pins = pinned;
        hits = next;
        notifyDataSetChanged();
    }

    // Hit has identity equality. Recycled views from an older result cannot operate on its keys.
    boolean owns(AbFlagSearch.Hit hit) { return hit != null && hits.contains(hit); }

    @Override public int getCount() { return hits.size(); }
    @Override public AbFlagSearch.Hit getItem(int position) { return hits.get(position); }
    @Override public long getItemId(int position) { return position; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        FlagRow row = recycled == null ? new FlagRow() : (FlagRow) recycled;
        S group = group(position);
        boolean first = position == 0 || group(position - 1) != group;
        boolean last = position == getCount() - 1 || group(position + 1) != group;
        row.bind(getItem(position), first, last, first ? group : null);
        return row;
    }

    // Only trim our own value hints. User keys and descriptions generated from them stay verbatim.
    private static final java.util.regex.Pattern HINT = java.util.regex.Pattern.compile(
            " \\((?:v?\\d+|true|false) = [^()]+\\)$");

    static String listTitle(String key, String description) {
        if (TextUtils.isEmpty(description)) return key;
        if (!AbLabCatalog.isFeatured(key)) return description;
        String title = HINT.matcher(AbLabCatalog.shortLabel(key, description)).replaceFirst("");
        return title.replace("2x", "2×").replace("3x", "3×");
    }

    /** Format the module's value as the getter would. A numeric 1 may represent a boolean. */
    static String moduleValue(char kind, String typed) {
        if (typed == null || kind == 'O') return null;
        String raw = AbLab.valueOf(typed);
        if (kind == 'Z' || kind == 'I' || kind == 'J') {
            Class<?> type = kind == 'Z' ? boolean.class : kind == 'I' ? int.class : long.class;
            Object value = raw;
            // Module numeric constants use Number.intValue() in boolean getters, including 2 or 3.
            if (kind == 'Z' && (AbLab.typeOf(typed) == 'I' || AbLab.typeOf(typed) == 'J')) {
                try { value = Long.parseLong(raw); } catch (NumberFormatException invalid) { return null; }
            }
            Object number = AbOverrides.convert(value, type, null);
            return number == null ? null : number.toString();
        }
        return AbLab.validateValue(kind, raw) == null ? raw : null;
    }

    /** A visible empty string is different from an unavailable value or a JSON null. */
    static String compact(String raw, int limit) {
        if (raw == null) return "—";
        if (raw.isEmpty()) return "\"\"";
        if (raw.length() > limit) {
            int end = Character.isHighSurrogate(raw.charAt(limit - 1)) ? limit - 1 : limit;
            raw = raw.substring(0, end) + "…";
        }
        return raw.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    private int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private TextView label(float size, int color, Typeface face, int lines) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }

    private S group(int index) {
        if (scope != 0) return null;
        String key = getItem(index).key;
        if (pins.contains(key)) return S.AB_PINNED;
        AbLabCatalog.Entry entry = AbLabCatalog.featured().get(key);
        return entry == null ? null : entry.group;
    }

    // Some experiments store a variant number. Never infer a switch from a 0 or 1 alone.
    private static boolean binaryNumber(String key) {
        switch (key) {
            case "background_play_enable": case "enable_pip_feed": case "enable_pip_feed_pad":
            case "fyp_auto_scroll": case "comment_by_shooting": case "comment_enable_live_photo":
            case "inbox_bb_archive_enable": case "audio_comment_publish": case "enable_self_repost":
            case "long_press_quick_comment": case "tt_comment_repost_interaction":
            case "repost_support_reply": case "repost_support_digg": case "camera_teleprompter_mode":
                return true;
            default: return false;
        }
    }

    private static Boolean binary(char kind, String typed) {
        if (typed == null) return null;
        if (kind == 'Z' && AbLab.typeOf(typed) == 'Z' && AbLab.validateValue('Z', AbLab.valueOf(typed)) != null) return null;
        String raw = moduleValue(kind, typed);
        if ("1".equals(raw) || "true".equals(raw)) return true;
        if ("0".equals(raw) || "false".equals(raw)) return false;
        return null;
    }

    static Boolean fallback(AbFlagSearch.Hit hit) {
        if (hit.kind != 'Z' && !((hit.kind == 'I' || hit.kind == 'J') && binaryNumber(hit.key))) return null;
        // A newly introduced variant must retain its actual numeric editor.
        if (hit.kind != 'Z' && ((hit.read != null && binary(hit.kind, hit.read) == null)
                || (hit.original != null && binary(hit.kind, hit.original) == null))) return null;
        Boolean module = binary(hit.kind, hit.module);
        if (module != null) return module;
        if (hit.module != null && moduleValue(hit.kind, hit.module) != null) return null;
        return binary(hit.kind, hit.read != null ? hit.read : hit.original);
    }

    static Boolean switchState(AbFlagSearch.Hit hit) {
        Boolean base = fallback(hit);
        if (base == null) return null;
        return hit.custom == null ? base : binary(hit.kind, hit.custom);
    }

    static boolean toggle(AbFlagSearch.Hit hit) {
        Boolean before = switchState(hit);
        if (before == null || AbLab.heldBack()) return false;
        boolean next = !before;
        if (fallback(hit) == next) AbLab.clear(hit.key);
        else AbLab.set(hit.key, hit.kind, hit.kind == 'Z' ? String.valueOf(next) : (next ? "1" : "0"));
        return true;
    }

    private final class FlagRow extends LinearLayout {
        final TextView heading = label(14, palette.textSecondary, Fonts.semibold(context), 2);
        final TextView title = label(16, palette.textPrimary, Fonts.semibold(context), 2);
        final TextView value = label(14, palette.textSecondary, Fonts.regular(context), 1);
        final LinearLayout body = new LinearLayout(context);
        final GradientDrawable surface = new GradientDrawable();
        final android.graphics.Paint line = new android.graphics.Paint();
        final int inset = dp(16);
        boolean divider;
        final float[] corners = new float[8];
        final FrameLayout switchButton = new FrameLayout(context);
        final Toggle toggle = new Toggle(context, palette);
        final ImageView reset = new ImageView(context);
        final ImageView arrow = new ImageView(context);
        AbFlagSearch.Hit hit;

        FlagRow() {
            super(AbCatalogUi.this.context);
            setOrientation(VERTICAL);
            heading.setPaddingRelative(dp(12), dp(12), dp(12), dp(8));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            addView(heading, new LayoutParams(-1, -2));
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.setMinimumHeight(dp(54));
            body.setPaddingRelative(dp(16), 0, dp(8), 0);
            surface.setColor(palette.card);
            body.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), surface, null));
            title.setPaddingRelative(0, dp(11), dp(8), dp(11));
            body.addView(title, new LayoutParams(0, -2, 1));
            value.setMaxWidth(dp(110));
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            value.setPaddingRelative(dp(2), 0, dp(4), 0);
            body.addView(value, new LayoutParams(-2, -2));
            arrow.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, palette.chevron, dp(18)));
            arrow.setScaleType(ImageView.ScaleType.CENTER);
            body.addView(arrow, new LayoutParams(dp(28), dp(48)));
            switchButton.addView(toggle, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            toggle.bind(switchButton);
            switchButton.setOnClickListener(Safe.click("ab switch", v -> {
                if (switchButton.getVisibility() == VISIBLE && quick.test(hit)) {
                    toggle.setChecked(!toggle.checked(), true);
                }
            }));
            body.addView(switchButton, new LayoutParams(dp(64), dp(52)));
            reset.setImageDrawable(new Glyph(Glyph.Kind.RESET, palette.textPrimary, dp(21)));
            reset.setScaleType(ImageView.ScaleType.CENTER);
            reset.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
            reset.setOnClickListener(Safe.click("ab reset", v -> {
                if (reset.getVisibility() == VISIBLE && hit.custom != null) quick.test(hit);
            }));
            body.addView(reset, new LayoutParams(dp(48), dp(48)));
            body.setFocusable(true);
            body.setOnClickListener(Safe.click("ab edit", v -> edit.accept(hit)));
            body.setOnLongClickListener(v -> {
                Safe.run("ab copy", () -> copy.accept(hit.key)).run();
                return true;
            });
            addView(body, new LayoutParams(-1, -2));
            line.setColor(palette.hairline);
            line.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * .65f));
        }

        @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
            super.dispatchDraw(canvas);
            if (divider) {
                float y = body.getBottom() - line.getStrokeWidth() / 2f;
                canvas.drawLine(inset, y, getWidth() - inset, y, line);
            }
        }

        void bind(AbFlagSearch.Hit item, boolean first, boolean last, S group) {
            boolean same = hit != null && hit.key.equals(item.key);
            hit = item;
            heading.setVisibility(group == null ? GONE : VISIBLE);
            if (group != null) heading.setText(I18n.get(group));
            if (divider == last) {
                divider = !last;
                invalidate();
            }
            java.util.Arrays.fill(corners, 0, 4, first ? dp(8) : 0);
            java.util.Arrays.fill(corners, 4, 8, last ? dp(8) : 0);
            surface.setCornerRadii(corners);
            String caption = listTitle(hit.key, hit.description);
            body.setTag(hit.key);
            title.setText(caption);
            boolean changed = hit.custom != null;
            boolean removable = scope == 2 && changed;
            Boolean state = switchState(item);
            boolean useSwitch = !removable && state != null && !AbLab.heldBack();
            switchButton.setVisibility(useSwitch ? VISIBLE : GONE);
            reset.setVisibility(removable ? VISIBLE : GONE);
            arrow.setVisibility(!removable && !useSwitch ? VISIBLE : GONE);
            switchButton.setTag(useSwitch ? "switch:" + hit.key : null);
            reset.setTag(removable ? "reset:" + hit.key : null);
            if (useSwitch) {
                switchButton.setContentDescription(caption);
                if (!same || toggle.checked() != state) toggle.setChecked(state, false);
            }
            if (removable) reset.setContentDescription(String.format(Locale.getDefault(), I18n.get(S.AB_RESET_LABEL), caption));
            String hint = null;
            if (!useSwitch && changed) {
                if (state != null) hint = I18n.get(state ? S.AB_STATE_ON : S.AB_STATE_OFF);
                else {
                    S variant = AbVariants.label(hit, AbLab.valueOf(hit.custom));
                    hint = I18n.get(variant != null ? variant : S.AB_LAB_CUSTOM_BADGE);
                }
            }
            value.setVisibility(hint == null ? GONE : VISIBLE);
            value.setText(hint);
            String accessible = changed ? caption + ". " + I18n.get(S.AB_LAB_CUSTOM_BADGE) : caption;
            if (hint != null && !hint.equals(I18n.get(S.AB_LAB_CUSTOM_BADGE))) accessible += ". " + hint;
            body.setContentDescription(accessible);
        }
    }
}
