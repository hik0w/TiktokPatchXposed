package com.golda.patchertiktok;

import android.content.Context;
import android.widget.ImageView;

/** Use the installed app's scalable icons. Never assume a resource number or ship its assets. */
final class HostIcons {
    private static final String TYPE = "com.bytedance.tux.icon.TuxIconView";

    private HostIcons() { }

    static ImageView create(Context context, String name, int size, int tint) {
        try {
            Class<?> type = Class.forName(TYPE, false, context.getClassLoader());
            ImageView image = (ImageView) type.getConstructor(Context.class).newInstance(context);
            configure(image, name, size, size, tint);
            return image;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    static boolean isIcon(Object view) {
        return view != null && TYPE.equals(view.getClass().getName());
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    static void configure(ImageView image, String name, int width, int height, int tint)
            throws ReflectiveOperationException {
        Context context = image.getContext();
        int id = context.getResources().getIdentifier("icon_" + name, "raw", context.getPackageName());
        if (id == 0) throw new NoSuchFieldException("icon_" + name);
        Class<?> type = image.getClass();
        type.getMethod("setIconRes", int.class).invoke(image, id);
        // TuxIconDrawable keeps its own dimensions, independent of the ImageView's measured size.
        type.getMethod("setIconWidth", int.class).invoke(image, width);
        type.getMethod("setIconHeight", int.class).invoke(image, height);
        type.getMethod("setTintColor", int.class).invoke(image, tint);
        // Tux can announce the icon's stock action ("Translate" for a globe) before the row.
        // The enclosing row already supplies the localized name and performs the action.
        image.setContentDescription(null);
        image.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
}
