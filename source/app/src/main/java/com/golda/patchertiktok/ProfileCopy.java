package com.golda.patchertiktok;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Long-press @username or bio on a profile to copy @username, User ID or bio text (#23).
 * Off by default. Uses named TikTok profile header components and User getters.
 */
final class ProfileCopy {
    private static final String BIO_COMPONENT =
            "com.ss.android.ugc.profile.platform.business.header.business.bio.business.signature.base.ProfileHeaderBaseSignatureComponent";
    private static final String ATTACHED_NAME = "com.golda.patchertiktok.profileCopyName";
    private static final String ATTACHED_BIO = "com.golda.patchertiktok.profileCopyBio";
    private static final Map<View, String> BIO_TEXTS = Collections.synchronizedMap(new WeakHashMap<>());

    private ProfileCopy() { }

    static void install(ClassLoader loader) {
        Class<?> bio = Hooks.findClass(BIO_COMPONENT, loader);
        if (bio == null) {
            RuntimeLog.log("profile copy: bio component not found");
            return;
        }
        Field textField = findTextField(bio);
        if (textField == null) {
            RuntimeLog.log("profile copy: bio text view field not found");
            return;
        }
        textField.setAccessible(true);
        int hooks = 0;
        for (Method method : Reflect.methods(bio)) {
            if (method.getReturnType() != void.class || Modifier.isStatic(method.getModifiers())) continue;
            if (method.getParameterCount() > 3) continue;
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (!Prefs.on(Prefs.COPY_PROFILE) && !Prefs.on(Prefs.BIO_LINKS)) return;
                    try {
                        Object view = textField.get(param.thisObject);
                        if (!(view instanceof TextView)) return;
                        attachBio((TextView) view, null);
                    } catch (Throwable ignored) { }
                }
            });
            hooks++;
        }
        RuntimeLog.log("profile copy: bio hooks=" + hooks);
    }

    /** Called from AuthorRegion.markProfile() when a profile header name and User are bound. */
    static void attachName(TextView name, Object user) {
        if (name == null || user == null) return;
        if (!Prefs.on(Prefs.COPY_PROFILE)) {
            if (Boolean.TRUE.equals(Hooks.getExtra(name, ATTACHED_NAME))) {
                Hooks.setExtra(name, ATTACHED_NAME, null);
                name.setOnLongClickListener(null);
            }
            return;
        }
        String handle = stringOf(Reflect.call(user, "getUniqueId"));
        String uid = stringOf(Reflect.call(user, "getUid"));
        String bio = stringOf(Reflect.call(user, "getSignature"));
        if (handle.isEmpty() && uid.isEmpty() && bio.isEmpty()) return;
        Hooks.setExtra(name, ATTACHED_NAME, Boolean.TRUE);
        name.setLongClickable(true);
        name.setOnLongClickListener(v -> {
            if (!Prefs.on(Prefs.COPY_PROFILE)) return false;
            try {
                PopupMenu menu = new PopupMenu(v.getContext(), v);
                if (!handle.isEmpty()) menu.getMenu().add(0, 1, 1, I18n.get(I18n.S.COPY_HANDLE));
                if (!uid.isEmpty()) menu.getMenu().add(0, 2, 2, I18n.get(I18n.S.COPY_UID));
                if (!bio.isEmpty()) menu.getMenu().add(0, 3, 3, I18n.get(I18n.S.COPY_BIO));
                if (menu.getMenu().size() == 0) return false;
                menu.setOnMenuItemClickListener(item -> {
                    int id = item.getItemId();
                    if (id == 1) copy(v.getContext(), "handle", "@" + handle, I18n.get(I18n.S.COPIED_HANDLE));
                    else if (id == 2) copy(v.getContext(), "uid", uid, I18n.get(I18n.S.COPIED_UID));
                    else if (id == 3) copy(v.getContext(), "bio", bio, I18n.get(I18n.S.COPIED_BIO));
                    return true;
                });
                menu.show();
                return true;
            } catch (Throwable error) {
                Safe.log("profile copy", error);
                return false;
            }
        });
    }

    static void attachBio(TextView bioView, String explicit) {
        if (bioView == null) return;
        if (explicit != null && !explicit.trim().isEmpty()) BIO_TEXTS.put(bioView, explicit.trim());
        if (Boolean.TRUE.equals(Hooks.getExtra(bioView, ATTACHED_BIO))) return;
        Hooks.setExtra(bioView, ATTACHED_BIO, Boolean.TRUE);
        bioView.setLongClickable(true);
        bioView.setOnLongClickListener(v -> {
            boolean copyEnabled = Prefs.on(Prefs.COPY_PROFILE);
            if (!copyEnabled && !Prefs.on(Prefs.BIO_LINKS)) return false;
            String text = BIO_TEXTS.get(v);
            if (text == null || text.isEmpty()) {
                CharSequence shown = ((TextView) v).getText();
                text = shown == null ? "" : shown.toString().trim();
            }
            if (text.isEmpty()) return false;
            if (Prefs.on(Prefs.BIO_LINKS)) {
                try {
                    PopupMenu menu = linkMenu((TextView) v, text);
                    if (menu != null) {
                        menu.show();
                        return true;
                    }
                } catch (RuntimeException | LinkageError ignored) { }
            }
            if (!copyEnabled) return false;
            copy(v.getContext(), "bio", text, I18n.get(I18n.S.COPIED_BIO));
            return true;
        });
    }

    /** No action on detection. The first item keeps copying available and each link shows its host. */
    static PopupMenu linkMenu(TextView anchor, String body) {
        if (!Prefs.on(Prefs.BIO_LINKS)) return null;
        java.util.List<String> links = BioLinks.find(body);
        if (links.isEmpty()) return null;
        Context context = anchor.getContext();
        CharSequence current = anchor.getText();
        String shown = current == null ? "" : current.toString();
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(0, 1, 0, I18n.get(I18n.S.COPY_BIO));
        String[] hosts = new String[links.size()];
        Map<String, Integer> counts = new java.util.HashMap<>();
        for (int i = 0; i < links.size(); i++) {
            hosts[i] = BioLinks.label(links.get(i));
            counts.merge(hosts[i], 1, Integer::sum);
        }
        // Keep the full address only when the domain alone cannot distinguish the choices.
        for (int i = 0; i < links.size(); i++) {
            String host = counts.get(hosts[i]) > 1 ? links.get(i) : hosts[i];
            String label = String.format(I18n.labelLocale(), I18n.get(I18n.S.OPEN_BIO_LINK), host);
            menu.getMenu().add(0, 2 + i, 1 + i, label);
        }
        menu.setOnMenuItemClickListener(item -> {
            if (!Prefs.on(Prefs.BIO_LINKS) || !android.text.TextUtils.equals(shown, anchor.getText())) return false;
            int id = item.getItemId();
            if (id == 1) copy(context, "bio", body, I18n.get(I18n.S.COPIED_BIO));
            else if (id >= 2 && id - 2 < links.size()) {
                if (!ExternalLinks.openBrowser(context, links.get(id - 2))) {
                    Toast.makeText(context, I18n.get(I18n.S.BROWSER_FAILED), Toast.LENGTH_SHORT).show();
                }
            } else return false;
            return true;
        });
        return menu;
    }

    private static Field findTextField(Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && TextView.class.isAssignableFrom(field.getType())) {
                    return field;
                }
            }
        }
        return null;
    }

    private static String stringOf(Object value) {
        return value instanceof String ? ((String) value).trim() : "";
    }

    private static void copy(Context context, String label, String text, String notice) {
        try {
            ClipboardManager board = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (board == null) return;
            board.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(context, notice, Toast.LENGTH_SHORT).show();
        } catch (Throwable error) {
            Safe.log("profile copy", error);
        }
    }
}
