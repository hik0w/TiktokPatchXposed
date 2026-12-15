package com.golda.patchertiktok;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/** Opens the same comment sheet as the visible feed button, without sending touch events. */
final class DoubleTapComments {
    private static final String COMPONENT = "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem";
    private static final String ABILITY = "com.ss.android.ugc.aweme.feed.assem.ability.IVideoCommentAbility";
    private static final String ITEM = "com.ss.android.ugc.aweme.feed.model.VideoItemParams";
    static final long DEBOUNCE_MS = 500L;

    // One entry per live comment component, not per post. TikTok reuses the same cell on scroll.
    private final Set<Object> buttons = Collections.newSetFromMap(new WeakHashMap<>());
    private final Class<?> itemType;
    private final Method click;
    private long lastOpened = -DEBOUNCE_MS;

    DoubleTapComments(Class<?> itemType, Method click) {
        this.itemType = itemType;
        this.click = click;
    }

    static DoubleTapComments install(ClassLoader loader) {
        try {
            Class<?> type = Hooks.findClass(COMPONENT, loader);
            Class<?> ability = Hooks.findClass(ABILITY, loader);
            Class<?> item = Hooks.findClass(ITEM, loader);
            if (type == null || item == null || ability == null || !ability.isAssignableFrom(type)) return null;
            Method click = null;
            for (Method entry : Reflect.methods(ability)) {
                if (entry.getReturnType() != void.class || entry.getParameterCount() != 1
                        || entry.getParameterTypes()[0] != int.class || Modifier.isStatic(entry.getModifiers())) continue;
                List<String> calls = Discovery.invokedBy(type.getName(), entry.getName());
                if (!calls.contains(item.getName() + "#getAweme")) continue;
                Method found = clickMethod(type, calls);
                if (found == null) continue;
                if (click != null && !click.equals(found)) return null;
                click = found;
            }
            if (click == null) return null;
            DoubleTapComments result = new DoubleTapComments(item, click);
            Method created = type.getDeclaredMethod("onViewCreated", View.class);
            return Hooks.tryHook(created, new Hooks.Hook() {
                @Override protected void after(Hooks.Call call) {
                    if (!call.hasThrowable()) result.track(call.thisObject);
                }
            }) ? result : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            return null;
        }
    }

    // Some builds install an empty OnClickListener and handle the icon via touch instead.
    // Use the (View, String) action shared by the icon and the native open-panel ability.
    static Method clickMethod(Class<?> type, List<String> calls) {
        Method click = null;
        for (Method method : Reflect.methods(type)) {
            if (method.getReturnType() != void.class || Modifier.isStatic(method.getModifiers())
                    || !Modifier.isPublic(method.getModifiers()) || method.getParameterCount() != 2
                    || !calls.contains(type.getName() + "#" + method.getName())) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params[0] != View.class || params[1] != String.class) continue;
            if (click != null) return null;
            click = method;
        }
        return click;
    }

    void track(Object component) {
        if (Looper.myLooper() == Looper.getMainLooper()) buttons.add(component);
    }

    void open(Object source, Method[] path) {
        if (Looper.myLooper() != Looper.getMainLooper() || buttons.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastOpened < DEBOUNCE_MS) return;
        Object host = Reflect.call(source, "getActivity");
        if (!(host instanceof Activity)) {
            Object context = Reflect.call(source, "getContext");
            if (!(context instanceof Context)) return;
            host = Views.activity((Context) context);
        }
        Activity activity = (Activity) host;
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) return;
        try {
            Object post = source;
            for (Method getter : path) {
                post = getter.invoke(post);
                if (post == null) return;
            }
            Object selected = null;
            View button = null;
            for (Object component : buttons) {
                Object content = Reflect.call(component, "getContentView");
                if (!(content instanceof View) || !available(activity, (View) content)) continue;
                if (boundPost(component) != post) continue;
                if (selected != null) return;
                selected = component;
                button = (View) content;
            }
            if (selected == null) return;
            lastOpened = now;
            click.invoke(selected, button, null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            // A missing panel or a recycled cell means no action. Never try another control.
        }
    }

    private static boolean available(Activity activity, View view) {
        if (view.getRootView() != activity.getWindow().peekDecorView() || !view.isAttachedToWindow()
                || !view.isShown() || !view.isEnabled() || !view.isClickable()) return false;
        // isShown() checks visibility flags, not the opacity of a recycled or fading action rail.
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            if (((View) parent).getAlpha() <= 0f) return false;
        }
        if (view.getAlpha() <= 0f) return false;
        Rect visible = new Rect();
        return view.getGlobalVisibleRect(visible) && visible.width() * 2 >= view.getWidth()
                && visible.height() * 2 >= view.getHeight();
    }

    /** Read the binding at gesture time, never retain a post or its identifier. */
    private Object boundPost(Object component) throws IllegalAccessException {
        Object proxy = Reflect.get(component, "cellProxy");
        if (proxy == null) return null;
        Object item = null;
        for (Class<?> type = proxy.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : Reflect.fields(type)) {
                if (Modifier.isStatic(field.getModifiers()) || !field.getType().isAssignableFrom(itemType)) continue;
                field.setAccessible(true);
                Object value = field.get(proxy);
                if (!itemType.isInstance(value)) continue;
                if (item != null && item != value) return null;
                item = value;
            }
        }
        return Reflect.call(item, "getAweme");
    }
}
