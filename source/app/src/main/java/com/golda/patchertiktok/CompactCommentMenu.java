package com.golda.patchertiktok;

import android.app.Activity;
import android.app.Dialog;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** 48.x has a second, compact menu. Supply real host rows before it measures its RecyclerView. */
final class CompactCommentMenu {
    private static final String FRAGMENT =
            "com.ss.android.ugc.aweme.comment.longpresspanel.ui.CommentGenreLongPressDialogFragment";
    private static final String MARK = "com.golda.patchertiktok.compactComment";
    private static final String FUNCTION = "kotlin.jvm.functions.Function0";

    private CompactCommentMenu() { }

    static boolean owns(Dialog dialog) { return Hooks.getExtra(dialog, MARK) != null; }

    static void install(ClassLoader loader, Class<?> model) {
        Class<?> fragment = Hooks.findClass(FRAGMENT, loader);
        if (fragment == null) return;
        Method bind = binding(fragment);
        Source source = source(fragment, model);
        if (bind == null || source == null) return;
        boolean hooked = Hooks.tryHook(bind, new Hooks.Hook() {
            @Override protected void before(Hooks.Call call) {
                if (!Prefs.on(Prefs.COMMENT_ACTIONS) && !Prefs.on(Prefs.COMMENT_MEDIA)) return;
                if (!(call.args[0] instanceof List)) return;
                List<?> original = (List<?>) call.args[0];
                if (original.isEmpty() || original.size() > 64 || original instanceof Extended) return;
                Object owner = Reflect.call(call.thisObject, "getActivity");
                Object window = Reflect.call(call.thisObject, "getDialog");
                if (!(owner instanceof Activity) || !(window instanceof Dialog)) return;
                Dialog dialog = (Dialog) window;
                Hooks.setExtra(dialog, MARK, Boolean.TRUE);
                Object comment = source.read();
                if (comment == null) return;
                Activity host = (Activity) owner;
                if (host.isFinishing() || host.isDestroyed()) return;
                List<DownloadModels.Item> media = Prefs.on(Prefs.COMMENT_MEDIA)
                        ? CommentMedia.media(comment) : Collections.emptyList();
                TextActions.Choice choice = TextActions.comment(comment);
                if (media.isEmpty() && choice == null) return;
                boolean sticker = !media.isEmpty() && Reflect.get(comment, "stickerStruct") != null;
                call.args[0] = extend(original, host, dialog, source, comment, media, sticker, choice);
            }
        });
        if (hooked) RuntimeLog.log("compact comment menu: ready");
    }

    /** One declared List -> void method in this specific fragment builds the adapter. */
    static Method binding(Class<?> fragment) {
        Method found = null;
        for (Method method : Reflect.methods(fragment)) {
            if (Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())
                    || method.getReturnType() != void.class || method.getParameterCount() != 1
                    || method.getParameterTypes()[0] != List.class) continue;
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    static final class Source {
        final Field context, comment;

        Source(Field context, Field comment) {
            this.context = context;
            this.comment = comment;
        }

        Object read() {
            try {
                Object current = context.get(null);
                return current == null ? null : comment.get(current);
            } catch (IllegalAccessException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }
    }

    /** Only the fragment's menu arguments have a direct Comment. Do not search other list cells. */
    static Source source(Class<?> fragment, Class<?> model) {
        Source found = null;
        for (Field outer : Reflect.fields(fragment)) {
            Class<?> type = outer.getType();
            if (!Modifier.isStatic(outer.getModifiers()) || type.isPrimitive() || type.isInterface()
                    || type.isArray() || type.getName().startsWith("java.")) continue;
            for (Field inner : Reflect.fields(type)) {
                if (Modifier.isStatic(inner.getModifiers()) || inner.getType() != model) continue;
                if (found != null) return null;
                outer.setAccessible(true);
                inner.setAccessible(true);
                found = new Source(outer, inner);
            }
        }
        return found;
    }

    /** Each callback belongs to one open menu. A dismissal, rebinding or second tap is a no-op. */
    static Runnable callback(Dialog dialog, Source source, Object comment, AtomicBoolean consumed, Runnable action) {
        return Safe.run("compact comment menu", () -> {
            if (!dialog.isShowing() || source.read() != comment || !consumed.compareAndSet(false, true)) return;
            try { action.run(); } finally { dialog.dismiss(); }
        });
    }

    private static final class Extended extends ArrayList<Object> {
        Extended(List<?> source) { super(source); }
    }

    static List<?> extend(List<?> original, Activity host, Dialog dialog, Source source, Object comment,
            List<DownloadModels.Item> media, boolean sticker, TextActions.Choice choice) {
        int position = -1;
        Constructor<?> ctor = null;
        for (int i = 0; i < original.size(); i++) {
            Object row = original.get(i);
            if (row == null) continue;
            Constructor<?> match = constructor(row.getClass());
            if (match == null) continue;
            if (ctor != null && !ctor.equals(match)) return original;
            if (ctor == null) { ctor = match; position = i + 1; }
        }
        if (ctor == null) return original;
        Constructor<?> factory = ctor;
        AtomicBoolean consumed = new AtomicBoolean();
        List<Object> added = new ArrayList<>(2);
        CommentMedia.actions(host, dialog, comment, media, sticker, choice, (title, icon, ignored, action) -> {
            int id = iconId(host, icon);
            if (id == 0) return;
            Object built = create(factory, title, id, callback(dialog, source, comment, consumed, action));
            if (built != null) added.add(built);
        });
        if (added.isEmpty()) return original;
        Extended copy = new Extended(original);
        copy.addAll(position, added);
        return copy;
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    private static int iconId(Activity host, String icon) {
        return host.getResources().getIdentifier("icon_" + icon, "raw", host.getPackageName());
    }

    static Constructor<?> constructor(Class<?> type) {
        Constructor<?> found = null;
        for (Constructor<?> ctor : Reflect.constructors(type)) {
            Class<?>[] p = ctor.getParameterTypes();
            if (p.length != 6 || p[0] != String.class || p[1] != Integer.class || p[2] != String.class
                    || !FUNCTION.equals(p[3].getName()) || !p[3].isInterface() || p[4].isPrimitive()
                    || p[5] != int.class) continue;
            if (found != null) return null;
            found = ctor;
        }
        return found;
    }

    /** The default-argument constructor supplies its own neutral row style and blank action name. */
    static Object create(Constructor<?> ctor, String title, int icon, Runnable action) {
        try {
            Class<?> function = ctor.getParameterTypes()[3];
            Object click = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function},
                    (proxy, method, args) -> {
                        if ("invoke".equals(method.getName()) && method.getParameterCount() == 0) action.run();
                        else if ("equals".equals(method.getName())) return args != null && proxy == args[0];
                        else if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                        else if ("toString".equals(method.getName())) return "CommentAction";
                        return null;
                    });
            ctor.setAccessible(true);
            return ctor.newInstance("", icon, title, click, null, 1 | 16);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return null;
        }
    }
}
