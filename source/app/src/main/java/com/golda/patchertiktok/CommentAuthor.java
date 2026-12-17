package com.golda.patchertiktok;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Who wrote a comment: the commenter's country flag (with "Author's country") and their @handle,
 * after the name in the comment row. The row is found by TikTok's comment cell bind (it calls
 * PowerCell.onBindItemView and reads the comment's language); the name is the row's text that
 * matches the commenter's nickname. Rows are reused, so what we add is remembered and replaced
 * on every bind. The flag is the region TikTok gives the account, not where the person is.
 */
final class CommentAuthor {
    private static final String CELL = "com.ss.android.ugc.aweme.commentv2.commentlist.powercell.BaseCommentCell";
    private static final String COMMENT = "com.ss.android.ugc.aweme.comment.model.Comment";
    private static final String POWER_CELL = "com.bytedance.ies.powerlist.PowerCell";
    /** Ignore a delayed bind after the same row has been assigned to a different comment. */
    private static final String BIND = "com.golda.patchertiktok.commentAuthorBind";
    private static final String NAME = "com.golda.patchertiktok.commentAuthorName";

    private static final List<Method> COMMENTS = new ArrayList<>();
    private static Field itemView;

    private CommentAuthor() { }

    static void install(ClassLoader loader) {
        Class<?> cell = Hooks.findClass(CELL, loader);
        Class<?> comment = Hooks.findClass(COMMENT, loader);
        if (cell == null || comment == null) {
            RuntimeLog.log("comment author unavailable: comment cell not found");
            return;
        }
        for (Method method : Reflect.methods(cell)) {
            if (method.getReturnType() == comment && method.getParameterCount() == 0 && !Modifier.isStatic(method.getModifiers())) {
                method.setAccessible(true);
                COMMENTS.add(method);
            }
        }
        itemView = Reflect.field(cell, "itemView");
        int binds = 0;
        for (Method method : Reflect.methods(cell)) {
            if (Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())
                    || method.getReturnType() != void.class || method.getParameterCount() != 1) continue;
            List<String> calls = Discovery.invokedBy(cell.getName(), method.getName());
            if (!calls.contains(POWER_CELL + "#onBindItemView") || !calls.contains(COMMENT + "#getCommentLanguage")) continue;
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (Prefs.on(Prefs.AUTHOR_REGION) || Prefs.on(Prefs.COMMENT_HANDLE)) bound(param.thisObject);
                }
            });
            binds++;
        }
        RuntimeLog.log("comment author: binds=" + binds + " comment getters=" + COMMENTS.size());
    }

    private static void bound(Object cell) {
        Object row = null;
        try {
            row = itemView == null ? null : itemView.get(cell);
        } catch (IllegalAccessException ignored) {
            // No row.
        }
        if (!(row instanceof ViewGroup)) return;
        ViewGroup view = (ViewGroup) row;
        Object binding = new Object();
        Hooks.setExtra(view, BIND, binding);
        Object comment = comment(cell);
        Object user = Reflect.call(comment, "getUser");
        Object nickname = Reflect.call(user, "getNickname");
        if (!(nickname instanceof String) || ((String) nickname).isEmpty()) {
            rememberName(view, null);
            return;
        }
        String code = Prefs.on(Prefs.AUTHOR_REGION) ? region(user) : null;
        String flag = RegionFlag.of(code);
        Object handle = Prefs.on(Prefs.COMMENT_HANDLE) ? Reflect.call(user, "getUniqueId") : null;
        String at = handle instanceof String && !((String) handle).isEmpty() && !handle.equals(nickname) ? "@" + handle : null;
        if (flag == null && at == null) {
            rememberName(view, null);
            return;
        }
        // TikTok can style the name a moment after the bind. Discard work for recycled rows.
        view.post(Safe.run("comment author", () -> {
            if (Hooks.getExtra(view, BIND) != binding) return;
            TextView name = nameLabel(view, (String) nickname);
            rememberName(view, name);
            if (name == null) return;
            if (flag != null) RegionCard.attach(name, code, user, null, comment);
            else RegionCard.clear(name);
            mark(name, at, flag);
        }));
    }

    private static Object comment(Object cell) {
        for (Method method : COMMENTS) {
            try {
                Object value = method.invoke(cell);
                if (value != null) return value;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Next getter.
            }
        }
        return null;
    }

    private static void rememberName(ViewGroup row, TextView name) {
        Object reference = Hooks.getExtra(row, NAME);
        TextView old = reference instanceof java.lang.ref.WeakReference
                ? (TextView) ((java.lang.ref.WeakReference<?>) reference).get() : null;
        if (old == name) return;
        if (old != null) {
            RegionCard.clear(old);
            mark(old, null, null);
        }
        Hooks.setExtra(row, NAME, name == null ? null : new java.lang.ref.WeakReference<>(name));
    }

    /** Reject longer nicknames and comment bodies that only start with this name. */
    private static TextView nameLabel(ViewGroup group, String nickname) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child instanceof TextView) {
                CharSequence text = ((TextView) child).getText();
                if (text == null) continue;
                int end = FeedAuthorLabel.originalEnd(text);
                while (end > 0 && (Character.isWhitespace(text.charAt(end - 1))
                        || text.charAt(end - 1) == '\ufffc')) end--;
                if (FeedAuthorLabel.matches(text, 0, end, nickname)) return (TextView) child;
            } else if (child instanceof ViewGroup) {
                // Replies sit in their own rows; stop at a list inside this one.
                if (Views.isRecycler(child)) continue;
                TextView found = nameLabel((ViewGroup) child, nickname);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void mark(TextView name, String handle, String flag) {
        CharSequence text = name.getText();
        if (text == null) return;
        int end = FeedAuthorLabel.originalEnd(text);
        if (end == text.length() && handle == null && flag == null) return;
        SpannableStringBuilder result = FeedAuthorLabel.original(text, end);
        if (handle != null) {
            int start = result.length();
            result.append(' ').append(handle);
            result.setSpan(new ForegroundColorSpan((name.getCurrentTextColor() & 0x00FFFFFF) | 0x99000000), start,
                    result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            result.setSpan(new RelativeSizeSpan(0.9f), start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (flag != null) result.append(' ').append(flag);
        if (result.toString().equals(text.toString())) return;
        FeedAuthorLabel.markSuffix(result, end);
        name.setText(result);
    }

    /**
     * TikTok's comment payload usually carries no country for the commenter; then the one seen for
     * the same @handle in the feed or on a profile is used, else no flag.
     */
    private static String region(Object user) {
        String code = AuthorRegion.userRegion(user);
        if (code != null) return code;
        Object handle = Reflect.call(user, "getUniqueId");
        return handle instanceof String ? AuthorRegion.seen((String) handle) : null;
    }
}
