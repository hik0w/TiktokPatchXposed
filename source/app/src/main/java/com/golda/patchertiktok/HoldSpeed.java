package com.golda.patchertiktok;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * The edge gesture and the release can call the very same float setter. Scope the change to
 * the synchronous start method. Never replace the player's shared speed or a later restoration.
 */
final class HoldSpeed {
    static final List<Integer> CHOICES = Collections.unmodifiableList(Arrays.asList(125, 150, 175, 0, 250, 300));
    private static final String EDGE = "com.ss.android.ugc.aweme.feed.longvideo.edgespeedup.EdgeSpeedupAssem";
    private static final String POST = "com.ss.android.ugc.aweme.feed.model.VideoItemParams#getAweme";

    private HoldSpeed() { }

    static boolean valid(long value) {
        return value == 0 || value == 125 || value == 150 || value == 175 || value == 250 || value == 300;
    }

    static boolean enabled() {
        long value = Prefs.number(Prefs.HOLD_SPEED);
        return Prefs.on(Prefs.EXTRA_GESTURES) && value != 0 && valid(value);
    }

    static void install(ClassLoader loader) {
        Class<?> component = Hooks.findClass(EDGE, loader);
        Method[] route = component == null ? null : locate(component, name -> Discovery.invokedBy(EDGE, name));
        if (route == null) {
            RuntimeLog.log("edge speed unavailable: no verified edge gesture");
            return;
        }
        Gate gate = new Gate();
        boolean ok = Hooks.tryHook(route[1], new Hooks.Hook() {
            @Override protected void before(Hooks.Call call) {
                if (!gate.accepts(call.thisObject, call.args[0]) || !Prefs.on(Prefs.EXTRA_GESTURES)) return;
                long choice = Prefs.number(Prefs.HOLD_SPEED);
                if (choice > 0 && valid(choice)) call.args[0] = choice / 100f;
            }
        }) && Hooks.tryHook(route[0], new Hooks.Hook() {
            @Override protected void before(Hooks.Call call) { gate.enter(call.thisObject); }
            @Override protected void after(Hooks.Call call) { gate.leave(); }
        });
        RuntimeLog.log(ok ? "edge speed: ready" : "edge speed unavailable: hook failed");
    }

    static final class Gate {
        private final ThreadLocal<java.util.ArrayDeque<Object>> stack = new ThreadLocal<>();
        void enter(Object component) {
            java.util.ArrayDeque<Object> owners = stack.get();
            if (owners == null) {
                owners = new java.util.ArrayDeque<>(2);
                stack.set(owners);
            }
            owners.push(component);
        }
        void leave() {
            java.util.ArrayDeque<Object> owners = stack.get();
            if (owners != null && !owners.isEmpty()) owners.pop();
            if (owners == null || owners.isEmpty()) stack.remove();
        }
        boolean accepts(Object component, Object requested) {
            java.util.ArrayDeque<Object> owners = stack.get();
            return component != null && owners != null && owners.peek() == component && Float.valueOf(2f).equals(requested);
        }
    }

    /** Discovery gives method names without signatures. Ambiguous overloads cannot be trusted. */
    static Method[] locate(Class<?> component, Function<String, List<String>> calls) {
        Method[] methods = Reflect.methods(component);
        Method setter = null;
        for (Method method : methods) {
            if (!candidate(methods, method, 1)) continue;
            List<String> body = calls.apply(method.getName());
            if (!body.contains(POST) || !callsSpeedGetter(body)) continue;
            if (setter != null) return null;
            setter = method;
        }
        if (setter == null) return null;
        String apply = component.getName() + "#" + setter.getName();
        Method start = null;
        for (Method method : methods) {
            if (!candidate(methods, method, 2)) continue;
            List<String> body = calls.apply(method.getName());
            if (!body.contains(apply) || !body.contains(POST) || !body.contains("android.view.View#getWidth")
                    || !body.contains("java.lang.System#currentTimeMillis")) continue;
            if (start != null) return null;
            start = method;
        }
        return start == null ? null : new Method[]{start, setter};
    }

    private static boolean candidate(Method[] methods, Method method, int count) {
        int flags = method.getModifiers();
        if (!Modifier.isPublic(flags) || Modifier.isStatic(flags) || Modifier.isAbstract(flags)
                || method.getReturnType() != void.class || method.getParameterCount() != count) return false;
        for (Class<?> parameter : method.getParameterTypes()) if (parameter != float.class) return false;
        for (Method other : methods) if (method != other && method.getName().equals(other.getName())) return false;
        return true;
    }

    private static boolean callsSpeedGetter(List<String> body) {
        for (String call : body) if (call.endsWith("#getSpeed")) return true;
        return false;
    }
}
