package com.golda.patchertiktok;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Matches only the method containing the existing query marker. 48.x removed one int. */
final class InboxQuery {
    final Method method;
    private final int selector;

    private InboxQuery(Method method, int selector) {
        this.method = method;
        this.selector = selector;
    }

    static InboxQuery resolve(ClassLoader loader, List<String> hits) {
        InboxQuery found = null;
        for (String hit : hits) {
            int hash = hit.lastIndexOf('#');
            if (hash < 1 || hash == hit.length() - 1) continue;
            Class<?> type;
            try {
                type = Class.forName(hit.substring(0, hash), false, loader);
            } catch (ClassNotFoundException | LinkageError ignored) {
                continue;
            }
            String name = hit.substring(hash + 1);
            for (Method method : Reflect.methods(type)) {
                if (!method.getName().equals(name) || Modifier.isStatic(method.getModifiers())
                        || method.getReturnType().isPrimitive() || method.isBridge()) continue;
                Class<?>[] p = method.getParameterTypes();
                if (p.length != 4 && p.length != 5) continue;
                int selector = p.length - 3;
                if (p[0] != int.class || (selector == 2 && p[1] != int.class)
                        || !p[selector].isEnum() || p[selector + 1].isPrimitive()
                        || p[selector + 2] != boolean.class || !hasAll(p[selector])) continue;
                if (found != null && !found.method.equals(method)) return null;
                found = new InboxQuery(method, selector);
            }
        }
        if (found != null) found.method.setAccessible(true);
        return found;
    }

    // Do not initialize a host enum or open the inbox during installation.
    private static boolean hasAll(Class<?> type) {
        for (Field field : Reflect.fields(type)) {
            if (field.isEnumConstant() && field.getName().equals("ALL")) return true;
        }
        return false;
    }

    Object invoke(Object target) throws ReflectiveOperationException {
        Class<?> type = method.getParameterTypes()[selector];
        for (Object value : type.getEnumConstants()) {
            if (!"ALL".equals(((Enum<?>) value).name())) continue;
            return selector == 1 ? method.invoke(target, -1, value, null, false)
                    : method.invoke(target, -1, -1, value, null, false);
        }
        return null;
    }
}
