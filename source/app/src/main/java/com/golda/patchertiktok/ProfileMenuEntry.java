package com.golda.patchertiktok;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.style.LineHeightSpan;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/** A single additional row at the end of Profile → ☰, in the menu's own scrolling content. */
final class ProfileMenuEntry {
    private static final String FRAGMENT = "com.ss.android.ugc.profile.business.profile.menu.ProfilePageMenuFragment";
    private static final String WATCH = "com.golda.patchertiktok.menuWatch";
    private static final Object ROW = new Object();

    private ProfileMenuEntry() { }

    static void install(ClassLoader loader) {
        Class<?> fragment = Hooks.findClass(FRAGMENT, loader);
        if (fragment == null) {
            RuntimeLog.log("profile menu unavailable: page not found");
            return;
        }
        Hooks.findAndHook(fragment, "onViewCreated", View.class, Bundle.class, new Hooks.Hook() {
            @Override protected void after(Hooks.Call call) {
                if (call.hasThrowable() || !(call.args[0] instanceof View)) return;
                View root = (View) call.args[0];
                WeakReference<Object> owner = new WeakReference<>(call.thisObject);
                root.post(Safe.run("profile menu", () -> watch(root, owner)));
            }
        });
        // Some installations populate the menu lazily, or replace its sections on a refresh.
        Hooks.hookAll(fragment, "onNodeShow", new Hooks.Hook() {
            @Override protected void after(Hooks.Call call) {
                Object root = Reflect.call(call.thisObject, "getView");
                WeakReference<Object> owner = new WeakReference<>(call.thisObject);
                if (root instanceof View) ((View) root).post(Safe.run("profile menu", () -> watch((View) root, owner)));
            }
        });
    }

    private static void watch(View root, WeakReference<Object> owner) {
        LinearLayout list = scrollingContent(root, 0);
        if (list == null) return;
        if (Hooks.getExtra(list, WATCH) == null) {
            Hooks.setExtra(list, WATCH, Boolean.TRUE);
            list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (b - t != ob - ot || r - l != or - ol) {
                    v.post(Safe.run("profile menu", () -> addIfReady(list, root, owner)));
                }
            });
        }
        addIfReady(list, root, owner);
    }

    private static LinearLayout scrollingContent(View root, int depth) {
        if (!(root instanceof ViewGroup) || depth > 7) return null;
        ViewGroup group = (ViewGroup) root;
        if ((root instanceof ScrollView || root.getClass().getName().endsWith("NestedScrollView"))
                && group.getChildCount() == 1 && group.getChildAt(0) instanceof LinearLayout) {
            LinearLayout content = (LinearLayout) group.getChildAt(0);
            return content.getOrientation() == LinearLayout.VERTICAL ? content : null;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            LinearLayout found = scrollingContent(group.getChildAt(i), depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    private static void addIfReady(LinearLayout list, View root, WeakReference<Object> owner) {
        if (!list.isAttachedToWindow() || list.getChildCount() < 2 || list.findViewWithTag(ROW) != null) return;
        Context context = list.getContext();
        int titleId = context.getResources().getIdentifier("title_tv", "id", context.getPackageName());
        if (titleId == 0) return;
        // Only look inside this fragment's menu. Do not depend on the language or the number of
        // server-configured sections. Appending a sibling preserves every native item index.
        TextView title = null;
        for (int i = list.getChildCount() - 1; i >= 0; i--) {
            View child = list.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            View text = child.findViewById(titleId);
            if (text instanceof TextView) { title = (TextView) text; break; }
        }
        if (title == null) return;
        I18n.use(context.getResources().getConfiguration().getLocales().get(0));
        String label = I18n.get(I18n.S.MOD_SETTINGS);
        // The title and the accessory both open the same settings activity.
        LinearLayout wrapper = new LinearLayout(context);
        View.OnClickListener open = Safe.click("profile menu", v -> {
            if (SettingsEntry.openFromProfile(wrapper)) dismissMenu(owner.get(), root);
        });
        View row;
        try {
            row = nativeRow(title, label, open);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            RuntimeLog.log("profile menu: using plain row, " + error.getClass().getSimpleName());
            row = plainRow(title, label, open);
        }
        // Keep tags and layout params used by the host cell under its control.
        wrapper.setTag(ROW);
        wrapper.addView(row, new LinearLayout.LayoutParams(-1, -2));
        list.addView(wrapper, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The profile menu is the final page of the host pager. The fragment's onBackPress
     * only records analytics on TikTok 48. A global Back could close our new activity. */
    static void dismissMenu(Object fragment, View root) {
        if (fragment == null || root == null || !root.isAttachedToWindow()
                || Reflect.call(fragment, "getView") != root
                || !"page_setting".equals(Reflect.call(fragment, "getHoxNodeTag"))) return;
        View parent = root;
        for (int level = 0; level < 4 && parent.getParent() instanceof View; level++) {
            parent = (View) parent.getParent();
            int id = parent.getId();
            if (id == View.NO_ID || id == 0) continue;
            try {
                if (!"viewpager".equals(parent.getResources().getResourceEntryName(id))) continue;
            } catch (android.content.res.Resources.NotFoundException ignored) {
                continue;
            }
            Object current = Reflect.call(parent, "getCurrentItem");
            Object count = Reflect.call(Reflect.call(parent, "getAdapter"), "getCount");
            if (!(current instanceof Integer) || !(count instanceof Integer)
                    || (int) current <= 0 || (int) current != (int) count - 1) return;
            // Use the host's own backward action, on this pager only. No synthetic system input.
            parent.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null);
            return;
        }
    }

    /** Ask the host for fresh instances of the actual text cell and disclosure accessory. */
    private static View nativeRow(TextView title, String label, View.OnClickListener open)
            throws ReflectiveOperationException {
        View model = title;
        for (int level = 0; level < 5 && model.getParent() instanceof View; level++) {
            model = (View) model.getParent();
            if (!(model instanceof LinearLayout)) continue;
            Class<?> type = model.getClass();
            Method getAccessory;
            try { getAccessory = type.getMethod("getAccessory"); }
            catch (NoSuchMethodException next) { continue; }
            Object existing = getAccessory.invoke(model);
            if (existing == null) continue;
            Context context = model.getContext();
            View cell = (View) type.getConstructor(Context.class, AttributeSet.class, int.class)
                    .newInstance(context, null, 0);
            type.getMethod("setTitle", CharSequence.class).invoke(cell, label);
            type.getMethod("setTitleMaxLines", int.class).invoke(cell, 2);
            ((LinearLayout) cell).setGravity(((LinearLayout) model).getGravity());
            type.getMethod("setWithSeparator", boolean.class).invoke(cell, false);
            setIcon(cell);
            Object arrow = existing.getClass().getConstructor(Context.class, AttributeSet.class)
                    .newInstance(context, null);
            Method attach = null;
            for (Method method : Reflect.methods(existing.getClass())) {
                if (!Modifier.isStatic(method.getModifiers()) && method.getReturnType() == void.class
                        && method.getParameterCount() == 1 && method.getParameterTypes()[0] == View.OnClickListener.class) {
                    if (attach != null) throw new NoSuchMethodException("multiple disclosure actions");
                    attach = method;
                }
            }
            if (attach == null) throw new NoSuchMethodException("disclosure action");
            attach.invoke(arrow, open);
            type.getMethod("setAccessory", getAccessory.getReturnType()).invoke(cell, arrow);
            if (!cell.hasOnClickListeners()) cell.setOnClickListener(open);
            carryInsets(model, cell, 0);
            TextView rendered = cell.findViewById(title.getId());
            if (rendered == null || !label.contentEquals(rendered.getText())) throw new NoSuchFieldException("title");
            rendered.setTextColor(title.getTextColors());
            rendered.setTypeface(title.getTypeface());
            if (rendered.getTextSize() != title.getTextSize()) {
                rendered.setTextSize(TypedValue.COMPLEX_UNIT_PX, title.getTextSize());
            }
            rendered.setEllipsize(TextUtils.TruncateAt.END);
            matchTitleLines(rendered, title, label);

            List<ImageView> icons = new ArrayList<>(2);
            collectIcons(cell, icons);
            if (icons.size() != 2) throw new NoSuchFieldException("disclosure icons");
            int color = title.getCurrentTextColor();
            HostIcons.configure(icons.get(0), "puzzle", dp(context, 20), dp(context, 20), color);
            HostIcons.configure(icons.get(1), "chevron_right_slim_thin_ltr", dp(context, 8), dp(context, 16),
                    (color & 0x00ffffff) | 0xa6000000);
            return cell;
        }
        throw new NoSuchMethodException("profile disclosure row");
    }

    /** A freshly constructed Tux cell may use a different line-height span than the menu.
     * Match the actual first line, so a scaled or wrapped title keeps its native baseline. */
    private static void matchTitleLines(TextView rendered, TextView sample, String label) {
        Layout layout = sample.getLayout();
        if (layout == null || layout.getLineCount() == 0) return;
        int ascent = layout.getLineAscent(0);
        int descent = layout.getLineDescent(0);
        if (ascent >= 0 || descent < 0 || descent - ascent < sample.getTextSize()) return;
        rendered.setIncludeFontPadding(false);
        rendered.setLineSpacing(0, 1);
        rendered.setMinHeight(0);
        rendered.setPaddingRelative(sample.getPaddingStart(), 0, sample.getPaddingEnd(), 0);
        rendered.setText(label, TextView.BufferType.SPANNABLE);
        if (!(rendered.getText() instanceof Spannable)) return;
        Spannable text = (Spannable) rendered.getText();
        for (LineHeightSpan span : text.getSpans(0, text.length(), LineHeightSpan.class)) text.removeSpan(span);
        LineHeightSpan metrics = (s, start, end, spanStart, lineTop, fm) -> {
            fm.top = fm.ascent = ascent;
            fm.bottom = fm.descent = descent;
        };
        text.setSpan(metrics, 0, text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void collectIcons(View view, List<ImageView> icons) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (HostIcons.isIcon(view)) icons.add((ImageView) view);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collectIcons(group.getChildAt(i), icons);
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    private static void setIcon(View cell) throws ReflectiveOperationException {
        Context context = cell.getContext();
        int id = context.getResources().getIdentifier("icon_puzzle", "raw", context.getPackageName());
        if (id == 0) throw new NoSuchFieldException("menu icon");
        for (Method method : Reflect.methods(cell.getClass())) {
            if (!method.getName().equals("setIcon") || method.getParameterCount() != 1) continue;
            Class<?> type = method.getParameterTypes()[0];
            if (type.isInterface() || type.isPrimitive()) continue;
            Object icon = type.getConstructor().newInstance();
            int ids = 0, sizes = 0;
            for (Field field : Reflect.fields(type)) {
                if (field.getType() != int.class || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                int initial = field.getInt(icon);
                if (initial == 0) { field.setInt(icon, id); ids++; }
                if (initial == -1) { field.setInt(icon, dp(context, 20)); sizes++; }
            }
            if (ids != 1 || sizes != 2) continue;
            method.invoke(cell, icon);
            return;
        }
        throw new NoSuchMethodException("menu icon");
    }

    /** Reuse only layout metrics. Do not copy native click actions, labels, tags or view IDs. */
    private static void carryInsets(View sample, View target, int depth) {
        if (depth > 5 || sample.getClass() != target.getClass()) return;
        target.setPaddingRelative(sample.getPaddingStart(), sample.getPaddingTop(),
                sample.getPaddingEnd(), sample.getPaddingBottom());
        if (sample.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                && target.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams src = (ViewGroup.MarginLayoutParams) sample.getLayoutParams();
            ViewGroup.MarginLayoutParams dst = (ViewGroup.MarginLayoutParams) target.getLayoutParams();
            dst.setMarginStart(src.getMarginStart());
            dst.setMarginEnd(src.getMarginEnd());
            dst.topMargin = src.topMargin;
            dst.bottomMargin = src.bottomMargin;
            if (target instanceof ImageView) { dst.width = src.width; dst.height = src.height; }
            target.setLayoutParams(dst);
        }
        if (!(sample instanceof ViewGroup)) return;
        ViewGroup a = (ViewGroup) sample, b = (ViewGroup) target;
        if (a.getChildCount() != b.getChildCount()) return;
        for (int i = 0; i < a.getChildCount(); i++) carryInsets(a.getChildAt(i), b.getChildAt(i), depth + 1);
    }

    private static View plainRow(TextView sample, String label, View.OnClickListener open) {
        Context context = sample.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(context, 24), dp(context, 12), dp(context, 24), dp(context, 12));
        row.setMinimumHeight(dp(context, 48));
        int color = sample.getCurrentTextColor();
        ImageView icon = HostIcons.create(context, "puzzle", dp(context, 20), color);
        if (icon == null) {
            icon = new ImageView(context);
            icon.setImageDrawable(new Glyph(Glyph.Kind.TUNE, color, dp(context, 20)));
        }
        row.addView(icon, dp(context, 20), dp(context, 20));
        TextView text = new TextView(context);
        text.setText(label);
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, sample.getTextSize());
        text.setTextColor(sample.getTextColors());
        text.setTypeface(sample.getTypeface());
        text.setIncludeFontPadding(false);
        text.setPaddingRelative(dp(context, 12), 0, dp(context, 8), 0);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView arrow = new ImageView(context);
        arrow.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, (color & 0x00ffffff) | 0xa6000000, dp(context, 16)));
        row.addView(arrow, dp(context, 16), dp(context, 16));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf((color & 0x00ffffff) | 0x18000000),
                null, new ColorDrawable(0xffffffff)));
        row.setContentDescription(label);
        row.setFocusable(true);
        row.setOnClickListener(open);
        return row;
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
