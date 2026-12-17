package com.golda.patchertiktok;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Date-less feed layouts (#21). Only remove text that we marked ourselves. */
final class FeedAuthorLabel {
    private static final String LAST = "com.golda.patchertiktok.feedAuthorLabel";
    private static final Object SUFFIX = new Object();

    private FeedAuthorLabel() { }

    static int originalEnd(CharSequence text) {
        if (text instanceof Spanned) {
            Spanned styled = (Spanned) text;
            int start = styled.getSpanStart(SUFFIX);
            if (start >= 0 && styled.getSpanEnd(SUFFIX) == text.length()) return start;
        }
        return text.length();
    }

    /** The name match must be exact. A mention, a prefix or the previous author's name is not enough. */
    static boolean matches(CharSequence text, int begin, int end, String value) {
        if (TextUtils.isEmpty(value)) return false;
        if (begin < end && text.charAt(begin) == '@' && end - begin == value.length() + 1) begin++;
        return end - begin == value.length() && TextUtils.regionMatches(text, begin, value, 0, value.length());
    }

    private static TextView find(View view, String name, String handle) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return null;
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (TextUtils.isEmpty(text)) return null;
            int start = 0, end = originalEnd(text);
            while (start < end && Character.isWhitespace(text.charAt(start))) start++;
            while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
            if (!matches(text, start, end, name) && !matches(text, start, end, handle)) return null;
            return view.getGlobalVisibleRect(new android.graphics.Rect()) ? (TextView) view : null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), name, handle);
                if (found != null) return found;
            }
        }
        return null;
    }

    // Even when the resource name has changed, TikTok 48 may already have the exact date
    // inserted by ExactTime. Check the neighbouring label before touching the author's name.
    private static boolean alreadyShown(TextView name, String date, String flag) {
        if (!(name.getParent() instanceof ViewGroup)) return false;
        ViewGroup line = (ViewGroup) name.getParent();
        for (int i = 0; i < line.getChildCount(); i++) {
            View other = line.getChildAt(i);
            if (other == name || !(other instanceof TextView) || other.getVisibility() != View.VISIBLE
                    || other.getAlpha() == 0f) continue;
            String value = ((TextView) other).getText().toString();
            String prefix = FeedDate.prefix(value);
            if (prefix == null) continue;
            if (date != null && RegionFlag.without(value).equals(prefix + date)) return true;
            if (flag != null && value.endsWith(" " + flag)) return true;
        }
        return false;
    }

    private static String value(Object object) {
        return object instanceof String ? ((String) object).trim() : null;
    }

    static void show(View feed, Object author, Object post, String code, String date) {
        String flag = RegionFlag.of(code);
        TextView name = null;
        if (author != null && (flag != null || date != null)) {
            String nickname = value(Reflect.call(author, "getNickname"));
            String handle = value(Reflect.call(author, "getUniqueId"));
            if (!TextUtils.isEmpty(nickname) || !TextUtils.isEmpty(handle)) name = find(feed, nickname, handle);
        }
        if (name != null && alreadyShown(name, date, flag)) name = null;
        TextView previous = previous(feed);
        if (previous != name) {
            if (previous != null) remove(previous);
            Hooks.setExtra(feed, LAST, name == null ? null : new WeakReference<>(name));
        }
        if (name == null) return;
        if (flag != null) RegionCard.attach(name, code, author, post, null);
        else RegionCard.clear(name);
        CharSequence text = name.getText();
        int end = originalEnd(text);
        String extra = (date != null ? " · " + date : "") + (flag != null ? " " + flag : "");
        if (end + extra.length() == text.length()
                && TextUtils.regionMatches(text, end, extra, 0, extra.length())) return;
        name.setText(withSuffix(text, end, extra));
    }

    static SpannableStringBuilder withSuffix(CharSequence text, int end, String suffix) {
        SpannableStringBuilder result = original(text, end);
        if (!suffix.isEmpty()) {
            result.append(suffix);
            markSuffix(result, end);
        }
        return result;
    }

    static void markSuffix(SpannableStringBuilder result, int start) {
        if (start < result.length()) result.setSpan(SUFFIX, start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    static SpannableStringBuilder original(CharSequence text, int end) {
        SpannableStringBuilder base = new SpannableStringBuilder(text, 0, end);
        base.removeSpan(SUFFIX);
        return base;
    }

    private static TextView previous(View feed) {
        Object ref = Hooks.getExtra(feed, LAST);
        return ref instanceof WeakReference ? (TextView) ((WeakReference<?>) ref).get() : null;
    }

    private static void remove(TextView label) {
        CharSequence text = label.getText();
        int end = originalEnd(text);
        if (end < text.length()) label.setText(original(text, end));
        RegionCard.clear(label);
    }

    static void clear(View feed) {
        TextView previous = previous(feed);
        if (previous == null) return;
        remove(previous);
        Hooks.setExtra(feed, LAST, null);
    }
}
