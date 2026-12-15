package com.golda.patchertiktok;

import android.view.View;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.function.Function;

/** Consume only the feed heart's long press. Neither a regular like nor Share is a target. */
final class QuickRepostGuard extends Hooks.Hook {
    private static final String HEART = "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem";
    private static final String HOLD = "Long press detected on digg button for aweme: ";
    private static final String PANEL = "long_press_like_panel";

    static void install(ClassLoader loader) {
        Method target;
        try {
            // A same-named component in another package is not the verified feed heart.
            target = find(Class.forName(HEART, false, loader), Discovery::methodsUsing);
        } catch (ClassNotFoundException | LinkageError unavailable) {
            target = null;
        }
        if (target == null || !Hooks.tryHook(target, new QuickRepostGuard())) {
            RuntimeLog.log("quick repost guard unavailable: no verified heart long press");
            return;
        }
        RuntimeLog.log("quick repost guard: ready");
    }

    /** Discovery caches the two literals by build, but records names without parameter types.
     * Reject even a differently typed overload, since either method could contain the strings. */
    static Method find(Class<?> type, Function<String, List<String>> uses) {
        String name = uniqueName(type, uses.apply(HOLD));
        if (name == null) return null;
        Method match = null;
        for (Method method : Reflect.methods(type)) {
            if (!name.equals(method.getName())) continue;
            int flags = method.getModifiers();
            if (match != null || !Modifier.isPublic(flags) || Modifier.isStatic(flags) || Modifier.isAbstract(flags)
                    || method.getReturnType() != boolean.class || method.getParameterCount() != 1
                    || method.getParameterTypes()[0] != View.class) return null;
            match = method;
        }
        return match != null && name.equals(uniqueName(type, uses.apply(PANEL))) ? match : null;
    }

    private static String uniqueName(Class<?> type, List<String> hits) {
        String prefix = type.getName() + "#";
        String name = null;
        for (String hit : hits) {
            if (!hit.startsWith(prefix)) continue;
            if (name != null) return null;
            name = hit.substring(prefix.length());
        }
        return name;
    }

    @Override protected void before(Hooks.Call call) {
        // Returning false would let Android turn the release into an ordinary click.
        if (Prefs.on(Prefs.BLOCK_HOLD_REPOST)) call.setResult(Boolean.TRUE);
    }
}
