package com.golda.patchertiktok;

import java.util.regex.Pattern;

/** Country flags as emoji, kept apart from Android classes for tests. */
final class RegionFlag {
    /** A flag appended earlier: a space and two regional indicator symbols at the end. */
    private static final Pattern APPENDED = Pattern.compile(" [\\x{1F1E6}-\\x{1F1FF}]{2}$");

    private RegionFlag() { }

    static boolean valid(String iso) {
        return iso != null && iso.length() == 2 && letter(iso.charAt(0)) && letter(iso.charAt(1));
    }

    private static boolean letter(char ch) {
        return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z');
    }

    /** "DE" → 🇩🇪. Use a single UTF-16 buffer instead of intermediate strings per feed item. */
    static String of(String iso) {
        if (!valid(iso)) return null;
        char[] pair = new char[4];
        Character.toChars(0x1F1E6 + Character.toUpperCase(iso.charAt(0)) - 'A', pair, 0);
        Character.toChars(0x1F1E6 + Character.toUpperCase(iso.charAt(1)) - 'A', pair, 2);
        return new String(pair);
    }

    static int at(String text) {
        // A two-indicator suffix always takes four UTF-16 units after its space.
        if (text.length() < 5 || text.charAt(text.length() - 5) != ' ') return -1;
        java.util.regex.Matcher matcher = APPENDED.matcher(text);
        return matcher.find(text.length() - 5) ? matcher.start() + 1 : -1;
    }

    /** The text without a flag appended earlier, so a reused label never collects two. */
    static String without(String text) {
        int start = at(text);
        return start < 0 ? text : text.substring(0, start - 1);
    }
}
