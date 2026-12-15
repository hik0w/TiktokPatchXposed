package com.golda.patchertiktok;

import android.view.MotionEvent;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/**
 * Intercept only the video's double tap. The heart and the rest of the action rail stay native.
 * Original "disable double tap like" by RSR1337 (PR #15).
 */
final class DoubleTapLike {
    private static final String FEED = "com.ss.android.ugc.feed.platform.panel.digg.DiggPanelComponent";
    private static final String[] HANDLERS = {FEED,
            "com.ss.android.ugc.aweme.feed.landscape.LandscapeFragmentPanel"};
    private static final String PAGER = "com.ss.android.ugc.feed.platform.panel.viewpager.IViewPagerComponentAbility";
    private static final String POST = "com.ss.android.ugc.aweme.feed.model.Aweme";

    private DoubleTapLike() { }

    static void install(ClassLoader loader) {
        DoubleTapComments comments = DoubleTapComments.install(loader);
        Coverage coverage = new Coverage();
        for (String name : HANDLERS) {
            Class<?> handler = Hooks.findClass(name, loader);
            if (handler == null) continue;
            Method[] methods = Reflect.methods(handler);
            Method[] path = comments != null && uniqueGesture(methods) ? resolve(handler, loader) : null;
            for (Method method : methods) {
                if (!"handleDoubleClick".equals(method.getName()) || method.getReturnType() != void.class
                        || Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())) continue;
                boolean supported = path != null && motionGesture(method);
                if (Hooks.tryHook(method, new Hooks.Hook() {
                    @Override protected void before(Hooks.Call call) {
                        dispatch(call, Prefs.doubleTapAction(), supported
                                ? () -> comments.open(call.thisObject, path) : null);
                    }
                })) {
                    coverage.installed(FEED.equals(name), method, supported);
                }
            }
        }
        RuntimeLog.log(coverage.status());
    }

    /** Landscape support cannot guarantee that a double tap in the main feed is intercepted. */
    static final class Coverage {
        private int hooks, routes;
        private boolean feedGesture, feedComments;

        void installed(boolean feed, Method method, boolean comments) {
            hooks++;
            if (comments) routes++;
            if (feed && motionGesture(method)) {
                feedGesture = true;
                feedComments |= comments;
            }
        }

        String status() {
            if (!feedGesture) return "double tap like unavailable: feed gesture not intercepted";
            if (!feedComments) return "double tap like: feed comment action unavailable";
            return "double tap like: hooks=" + hooks + " comment routes=" + routes;
        }
    }

    private static boolean motionGesture(Method method) {
        return method.getParameterCount() == 1 && method.getParameterTypes()[0] == MotionEvent.class;
    }

    /** Discovery merges a method's overloads. Only use its calls to open a sheet when unambiguous. */
    static boolean uniqueGesture(Method[] methods) {
        Method gesture = null;
        for (Method method : methods) {
            if (!"handleDoubleClick".equals(method.getName())) continue;
            if (gesture != null) return false;
            gesture = method;
        }
        return gesture != null && motionGesture(gesture) && gesture.getReturnType() == void.class
                && !Modifier.isStatic(gesture.getModifiers()) && !Modifier.isAbstract(gesture.getModifiers());
    }

    static void dispatch(Hooks.Call call, String action, Runnable comments) {
        if ("like".equals(action)) return;
        call.setResult(null);
        if (!"comments".equals(action) || comments == null) return;
        try {
            comments.run();
        } catch (Throwable ignored) {
            // Hooks.before clears returnEarly on an exception. Never fall back to a real like.
        }
    }

    private static Method[] resolve(Class<?> handler, ClassLoader loader) {
        try {
            return postPath(handler, Hooks.findClass(PAGER, loader), Hooks.findClass(POST, loader),
                    Discovery.invokedBy(handler.getName(), "handleDoubleClick"));
        } catch (RuntimeException | LinkageError incompatible) {
            return null;
        }
    }

    /** Follow the getters the host's own gesture uses. Never use a last-seen or preloaded post. */
    static Method[] postPath(Class<?> handler, Class<?> pager, Class<?> post, List<String> calls) {
        if (post == null) return null;
        // A direct post and a pager in the same gesture may refer to different cells.
        Method page = null;
        for (Method method : Reflect.methods(handler)) {
            Class<?> type = method.getReturnType();
            if ((type != post && type != pager) || !calledGetter(method, calls)) continue;
            if (page != null) return null;
            page = method;
        }
        if (page == null) return null;
        if (page.getReturnType() == post) return new Method[]{page}; // Landscape player
        Method cell = null, current = null;
        for (Method method : Reflect.methods(pager)) {
            if (!calledGetter(method, calls) || !calls.contains(method.getReturnType().getName() + "#getAweme")) continue;
            Method item = Reflect.method(method.getReturnType(), "getAweme");
            if (item == null || item.getReturnType() != post || Modifier.isStatic(item.getModifiers())) continue;
            if (cell != null) return null;
            cell = method;
            current = item;
        }
        return cell == null ? null : new Method[]{page, cell, current};
    }

    private static boolean calledGetter(Method method, List<String> calls) {
        return method.getParameterCount() == 0 && Modifier.isPublic(method.getModifiers())
                && !Modifier.isStatic(method.getModifiers())
                && calls.contains(method.getDeclaringClass().getName() + "#" + method.getName());
    }
}
