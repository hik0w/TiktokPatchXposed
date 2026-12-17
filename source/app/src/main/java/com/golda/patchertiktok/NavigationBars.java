package com.golda.patchertiktok;

import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.WeakHashMap;

/** TikTok's own feed tabs. No system UI flags, screen-wide lookups or timers. */
final class NavigationBars {
    private static final String BOTTOM = "com.ss.android.ugc.aweme.hometab.base.BottomTabNode";
    private static final String TOP = "com.ss.android.ugc.aweme.homepage.ui.view.tab.top.TopTabLayoutAbility";
    private static final String LOG = "navigation bars";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final NavigationBars LIVE = new NavigationBars();
    static final float DIM = 0.48f;

    enum Kind { TOP, BOTTOM, FRIENDS, CREATE }

    // Only the main thread touches this map. Values never hold a reference back to their key.
    private final Map<View, Entry> entries = new WeakHashMap<>();
    private boolean dimTop, dimBottom, hideFriends, hideCreate;

    static void install(ClassLoader loader) {
        LIVE.refresh();
        Prefs.listen(() -> onMain(LIVE::refresh));
        boolean single = installBottom(Hooks.findClass(BOTTOM, loader));
        boolean group = installBottom(Hooks.findClass(BOTTOM + "Group", loader));
        boolean top = installTop(Hooks.findClass(TOP, loader));
        if (!single && !group) RuntimeLog.log("navigation bars unavailable: bottom tab factory");
        if (!top) RuntimeLog.log("navigation bars unavailable: top tab strip");
    }

    private static void onMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else MAIN.post(Safe.run(LOG, action));
    }

    /** Both node types have a single instance factory. The name changes between TikTok versions. */
    static Method factory(Class<?> node) {
        if (node == null) return null;
        Method match = null;
        for (Method method : Reflect.methods(node)) {
            if (method.getReturnType() != View.class || method.getParameterCount() != 1
                    || Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())
                    || !method.getParameterTypes()[0].isInterface()) continue;
            if (match != null) return null;
            match = method;
        }
        return match;
    }

    private static boolean installBottom(Class<?> node) {
        Method method = factory(node);
        if (method == null) return false;
        return Hooks.tryHook(method, new Hooks.Hook() {
            @Override protected void after(Hooks.Call call) {
                if (!(call.getResult() instanceof View)) return;
                View view = (View) call.getResult();
                Kind kind = bottomKind(Reflect.call(call.thisObject, "tag"));
                onMain(() -> LIVE.bind(view, kind));
            }
        });
    }

    static Kind bottomKind(Object tag) {
        if (!(tag instanceof String) || ((String) tag).isEmpty()) return null;
        if ("FRIENDS_TAB".equals(tag)) return Kind.FRIENDS;
        if ("PUBLISH".equals(tag)) return Kind.CREATE;
        // A Shop or Discover tab can occupy exactly the same slot. Never hide it by position.
        return Kind.BOTTOM;
    }

    private static boolean installTop(Class<?> type) {
        if (type == null) return false;
        for (Constructor<?> constructor : Reflect.constructors(type)) {
            Class<?>[] args = constructor.getParameterTypes();
            if (args.length != 2 || !HorizontalScrollView.class.isAssignableFrom(args[0])
                    || args[1] != FrameLayout.class) continue;
            return Hooks.tryHook(constructor, new Hooks.Hook() {
                @Override protected void after(Hooks.Call call) {
                    if (!(call.args[0] instanceof HorizontalScrollView)) return;
                    View strip = (View) call.args[0];
                    onMain(() -> LIVE.bindStrip(strip));
                }
            });
        }
        return false;
    }

    private final View.OnAttachStateChangeListener stripListener = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View strip) {
            try {
                bind(topTarget(strip), Kind.TOP);
            } catch (Throwable error) {
                Safe.log(LOG, error);
            }
        }
        @Override public void onViewDetachedFromWindow(View strip) { }
    };

    private void bindStrip(View strip) {
        strip.removeOnAttachStateChangeListener(stripListener);
        strip.addOnAttachStateChangeListener(stripListener);
        if (strip.isAttachedToWindow()) stripListener.onViewAttachedToWindow(strip);
    }

    /** Match the container returned by TopTabLayoutAbility on both checked builds. A different
     * layout still has a known tab strip, but we have no reason to fade its other ancestors. */
    static View topTarget(View strip) {
        ViewParent parent = strip.getParent();
        for (int depth = 0; depth < 10 && parent instanceof View; depth++, parent = parent.getParent()) {
            View view = (View) parent;
            if (view == strip.getRootView() || view.getId() == android.R.id.content) break;
            int id = view.getId();
            if (id != 0x7f0a6f86 && id != 0x7f0a6fbf) continue;
            try {
                String name = view.getResources().getResourceEntryName(id);
                if (id == 0x7f0a6f86 && "wdu".equals(name) || id == 0x7f0a6fbf && "v2v".equals(name)) return view;
            } catch (Resources.NotFoundException ignored) {
                // Dynamic or reused ID.
            }
        }
        return strip;
    }

    private void refresh() {
        configure(Prefs.on(Prefs.DIM_TOP_BAR), Prefs.on(Prefs.DIM_BOTTOM_BAR),
                Prefs.on(Prefs.HIDE_FRIENDS_TAB), Prefs.on(Prefs.HIDE_CREATE_TAB));
    }

    void configure(boolean top, boolean bottom, boolean friends, boolean create) {
        if (dimTop == top && dimBottom == bottom && hideFriends == friends && hideCreate == create) return;
        dimTop = top;
        dimBottom = bottom;
        hideFriends = friends;
        hideCreate = create;
        for (Map.Entry<View, Entry> pair : entries.entrySet()) {
            View view = pair.getKey();
            if (view != null) pair.getValue().update(view);
        }
    }

    void bind(View view, Kind kind) {
        Entry old = entries.get(view);
        if (old != null && old.kind != kind) {
            old.stop(view);
            entries.remove(view);
            old = null;
        }
        if (kind == null) return;
        if (old == null) {
            old = new Entry(kind);
            entries.put(view, old);
        }
        old.update(view);
    }

    private final class Entry implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        final Kind kind;
        boolean watching;
        boolean hidden;
        float previous = Float.NaN;

        Entry(Kind kind) { this.kind = kind; }

        boolean dim() { return kind == Kind.TOP ? dimTop : dimBottom; }
        boolean hide() { return kind == Kind.FRIENDS && hideFriends || kind == Kind.CREATE && hideCreate; }

        void update(View view) {
            if (!dim() && !hide()) {
                stop(view);
                return;
            }
            if (!watching) {
                watching = true;
                view.addOnAttachStateChangeListener(this);
                view.addOnLayoutChangeListener(this);
            }
            if (view.isAttachedToWindow()) apply(view, dim(), hide());
        }

        void stop(View view) {
            if (!watching) return;
            watching = false;
            view.removeOnLayoutChangeListener(this);
            view.removeOnAttachStateChangeListener(this);
            apply(view, false, false);
        }

        // Only undo changes this entry made. Don't reveal a tab the host had already hidden,
        // amplify a fade, or compound the opacity across repeated binds and layout passes.
        void apply(View view, boolean dim, boolean hide) {
            try {
                int visibility = view.getVisibility();
                if (visibility != View.GONE) hidden = false;
                if (hide && visibility == View.VISIBLE) {
                    hidden = true;
                    view.setVisibility(View.GONE);
                } else if (!hide && hidden) {
                    hidden = false;
                    view.setVisibility(View.VISIBLE);
                }
                float current = view.getAlpha();
                if (current != DIM) previous = Float.NaN;
                if (dim && current > DIM) {
                    previous = current;
                    view.setAlpha(DIM);
                } else if (!dim && !Float.isNaN(previous)) {
                    view.setAlpha(previous);
                    previous = Float.NaN;
                }
            } catch (Throwable error) {
                Safe.log(LOG, error);
            }
        }

        @Override public void onViewAttachedToWindow(View view) { if (watching) apply(view, dim(), hide()); }
        @Override public void onViewDetachedFromWindow(View view) { apply(view, false, false); }
        @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            if (watching && view.isAttachedToWindow()) apply(view, dim(), hide());
        }
    }
}
