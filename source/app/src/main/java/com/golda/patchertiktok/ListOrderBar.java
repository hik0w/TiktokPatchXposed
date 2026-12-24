package com.golda.patchertiktok;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import java.lang.reflect.Method;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A small bar over the user's own liked, saved and reposted videos. It says how the list is sorted
 * and what it is narrowed down to, and opens {@link ListOrderSheet}. It floats above the grid, so
 * nothing in TikTok's own layout has to change for it.
 */
final class ListOrderBar extends LinearLayout {
    private static final int INK = 0xFFFFFFFF;
    /** How long the look at what covers the lower end of the screen is good for. */
    private static final long LOOK_MS = 300L;
    /** Bars on the screen; only the main thread uses it. */
    private static final Set<ListOrderBar> SHOWN = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final ListOrder.Kind kind;
    private final FrameLayout host;
    private final Rect visible = new Rect();
    private final int[] spot = new int[2];
    private final ViewTreeObserver.OnPreDrawListener follow = Safe.preDraw("list order", this::follow);
    private long looked;
    private int clear;

    /** The tabs of a profile. Each of them is a FrameLayout with the grid somewhere inside. */
    static int install(ClassLoader loader) {
        return hook(loader, ListOrder.Kind.LIKED, "com.ss.android.ugc.profile.business.profile.tab.ProfileLikesAwemeListFragment")
                + hook(loader, ListOrder.Kind.SAVED, "com.ss.android.ugc.aweme.favorites.business.video.FavoriteVideoTabRootFragment")
                + hook(loader, ListOrder.Kind.REPOSTS, "com.ss.android.ugc.aweme.upvote.detail.reposttab.RepostProfileListFragment");
    }

    private static int hook(ClassLoader loader, ListOrder.Kind kind, String tab) {
        Class<?> type = Hooks.findClass(tab, loader);
        if (type == null) return 0;
        return Hooks.hookAll(type, "onViewCreated", new Hooks.Hook() {
            @Override protected void after(Hooks.Call call) {
                if (call.args.length == 0 || !(call.args[0] instanceof FrameLayout)) return;
                FrameLayout root = (FrameLayout) call.args[0];
                if (kind != ListOrder.Kind.SAVED && !ListOrder.mine(call.thisObject)) return;
                root.addView(new ListOrderBar(root, kind),
                        new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            }
        }) > 0 ? 1 : 0;
    }

    /** Shows what is chosen now, on every bar on the screen. */
    static void refresh() {
        Runnable update = Safe.run("list order", () -> {
            for (ListOrderBar bar : new ArrayList<>(SHOWN)) bar.fill();
        });
        if (Looper.myLooper() == Looper.getMainLooper()) update.run();
        else MAIN.post(update);
    }

    private ListOrderBar(FrameLayout host, ListOrder.Kind kind) {
        super(host.getContext());
        this.host = host;
        this.kind = kind;
        setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xF2232326);
        shape.setStroke(Math.max(1, dp(0.5f)), 0x33FFFFFF);
        shape.setCornerRadius(dp(21));
        setBackground(shape);
        setClipToOutline(true);
        setElevation(dp(6));
        setVisibility(INVISIBLE);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        SHOWN.add(this);
        getViewTreeObserver().addOnPreDrawListener(follow);
        fill();
    }

    @Override protected void onDetachedFromWindow() {
        SHOWN.remove(this);
        getViewTreeObserver().removeOnPreDrawListener(follow);
        super.onDetachedFromWindow();
    }

    /** Keeps the bar at the lower end of what can be seen of the tab, however far the profile is scrolled. */
    private boolean follow() {
        boolean show = Prefs.on(Prefs.LIST_BAR) && host.getGlobalVisibleRect(visible);
        if (show) {
            long now = SystemClock.uptimeMillis();
            if (now - looked > LOOK_MS) {
                looked = now;
                clear = clear();
            }
            host.getLocationInWindow(spot);
            float y = Math.min(visible.bottom, clear) - dp(14) - getHeight() - spot[1];
            // Too little of the tab is on the screen.
            show = y >= visible.top - spot[1] + dp(8);
            if (show && getTranslationY() != y) setTranslationY(y);
        }
        int visibility = show ? VISIBLE : INVISIBLE;
        if (getVisibility() != visibility) setVisibility(visibility);
        return true;
    }

    /** Where TikTok's tab bar begins, or the system's: the lowest free line of the window. */
    private int clear() {
        View root = getRootView();
        int height = root.getHeight();
        WindowInsets insets = root.getRootWindowInsets();
        int system = insets == null ? 0 : Build.VERSION.SDK_INT >= 30
                ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom : insets.getStableInsetBottom();
        int free = height - system;
        int[] at = new int[2];
        for (View view = host; view.getParent() instanceof ViewGroup; view = (View) view.getParent()) {
            ViewGroup parent = (ViewGroup) view.getParent();
            // Later children lie in front of earlier ones.
            for (int i = parent.indexOfChild(view) + 1; i < parent.getChildCount(); i++) {
                View other = parent.getChildAt(i);
                if (!other.isShown() || other.getWidth() < root.getWidth() * 0.9f || other.getHeight() > height / 4) continue;
                other.getLocationInWindow(at);
                if (at[1] > height / 2 && at[1] + other.getHeight() >= height - system - dp(2)) free = Math.min(free, at[1]);
            }
        }
        return free;
    }

    private void fill() {
        removeAllViews();
        int order = kind.order();
        addPart(kind.loading.get() > 0 ? spinner() : icon(Glyph.Kind.SORT, 17), I18n.get(ListOrder.ORDERS[order]), null,
                view -> ListOrderSheet.show(Views.activity(getContext()), kind, false));
        String words = kind.words;
        if (words.isEmpty()) {
            addPart(icon(Glyph.Kind.SEARCH, 17), null, I18n.get(S.SEARCH),
                    view -> ListOrderSheet.show(Views.activity(getContext()), kind, true));
        } else {
            addPart(null, words, I18n.get(S.SEARCH_CLEAR), view -> {
                kind.words = "";
                ListOrder.changed(kind);
            });
        }
        if (kind.fromMs != 0 && order != OrderedList.SHUFFLE) {
            addPart(null, date(kind.fromMs), I18n.get(S.SEARCH_CLEAR), view -> {
                kind.fromMs = 0;
                ListOrder.changed(kind);
            });
        }
        scrollUp();
    }

    static String date(long ms) { return DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale()).format(new Date(ms)); }

    /** A part that names an action beside its text takes its text away when it is tapped. */
    private void addPart(View icon, String label, String action, View.OnClickListener click) {
        Context context = getContext();
        if (getChildCount() > 0) {
            View line = new View(context);
            line.setBackgroundColor(0x33FFFFFF);
            addView(line, new LayoutParams(Math.max(1, dp(0.5f)), dp(18)));
        }
        LinearLayout part = new LinearLayout(context);
        part.setGravity(Gravity.CENTER);
        part.setMinimumHeight(dp(42));
        part.setMinimumWidth(dp(48));
        part.setPaddingRelative(dp(14), 0, dp(14), 0);
        part.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, new ColorDrawable(INK)));
        if (icon != null) part.addView(icon, new LayoutParams(dp(17), dp(17)));
        if (label != null) {
            TextView text = new TextView(context);
            text.setText(label);
            text.setTextColor(INK);
            text.setTextSize(14);
            text.setTypeface(Fonts.semibold(context));
            text.setSingleLine(true);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setMaxWidth(dp(130));
            LayoutParams params = new LayoutParams(-2, -2);
            if (icon != null) params.setMarginStart(dp(7));
            part.addView(text, params);
            if (action != null) {
                LayoutParams cross = new LayoutParams(dp(13), dp(13));
                cross.setMarginStart(dp(7));
                part.addView(icon(Glyph.Kind.CLOSE, 13), cross);
            }
        }
        part.setContentDescription(label == null ? action : action == null ? label : label + ", " + action);
        part.setOnClickListener(Safe.click("list order", click));
        addView(part, new LayoutParams(-2, -2));
    }

    private ImageView icon(Glyph.Kind glyph, int size) {
        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(new Glyph(glyph, INK, dp(size)));
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private View spinner() {
        ProgressBar spinner = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(INK));
        return spinner;
    }

    /** While another order loads, so that it is seen from its beginning. */
    private void scrollUp() {
        if (kind.loading.get() == 0) return;
        List<View> pending = new ArrayList<>();
        pending.add(host);
        for (int i = 0; i < pending.size() && i < 200; i++) {
            View view = pending.get(i);
            if (Views.isRecycler(view)) {
                if (view.isShown()) toTop(view);
            } else if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int child = 0; child < group.getChildCount(); child++) pending.add(group.getChildAt(child));
            }
        }
    }

    private static void toTop(View list) {
        try {
            Method scroll = list.getClass().getMethod("scrollToPosition", int.class);
            scroll.invoke(list, 0);
        } catch (ReflectiveOperationException unavailable) {
            // It stays where it is.
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
