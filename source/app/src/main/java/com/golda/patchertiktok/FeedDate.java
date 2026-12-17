package com.golda.patchertiktok;

/** The date and the view counter occupy the same slot on TikTok 48. */
final class FeedDate {
    private static final long EARLIEST = 1_400_000_000_000L;
    private static final long DAY = 86_400_000L;

    private FeedDate() { }

    /** Model builds normally use seconds. Some callers already pass milliseconds. */
    static long millis(Object value, long now) {
        if (!(value instanceof Long)) return 0;
        long time = (Long) value;
        if (time < EARLIEST / 1000L) return 0;
        if (time < EARLIEST) time *= 1000L;
        return time >= EARLIEST && time < now + DAY ? time : 0;
    }

    /** A visible id can still be an empty placeholder while TikTok is binding a post. */
    static boolean hasContent(CharSequence text) {
        if (text == null) return false;
        int i = skipSpace(text, 0);
        if (i == text.length()) return false;
        if (text.charAt(i) == '·' || text.charAt(i) == '•') i = skipSpace(text, i + 1);
        return i < text.length();
    }

    /** Keep TikTok's separator, including RTL marks and non-breaking spaces. */
    static String prefix(String text) {
        if (text == null) return null;
        int i = skipSpace(text, 0);
        if (i == text.length() || (text.charAt(i) != '·' && text.charAt(i) != '•')) return null;
        int end = skipSpace(text, i + 1);
        return end < text.length() ? text.substring(0, end) : null;
    }

    /** Format both pieces while the same post is bound. Never carry the previous post's flag. */
    static String label(String original, String exact, String flag) {
        String prefix = prefix(original);
        if (prefix == null) return original;
        String date = exact == null ? RegionFlag.without(original) : prefix + exact;
        return flag == null ? date : date + " " + flag;
    }

    private static int skipSpace(CharSequence s, int start) {
        while (start < s.length()) {
            char ch = s.charAt(start);
            if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch)
                    && ch != '\u200e' && ch != '\u200f' && ch != '\u061c') break;
            start++;
        }
        return start;
    }

    /** One bind may run inside another. Never use a previous post's timestamp for a nested row. */
    static final class Bind {
        final Bind parent;
        private final Object post;
        private boolean dateBranch;

        Bind(Bind parent, Object post) {
            this.parent = parent;
            this.post = post;
        }

        void scheduled(Object item, Object result) {
            if (post != null && item == post) dateBranch = Boolean.FALSE.equals(result);
        }

        Object datedPost() {
            return dateBranch ? post : null;
        }
    }
}
