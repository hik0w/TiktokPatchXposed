package com.golda.patchertiktok;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Android-free language eligibility and bounded, monotonic dispatch accounting. */
final class CommentTranslatePolicy {
    private static final Pattern TAG = Pattern.compile("[a-z]{2,3}(-[a-z0-9]{2,8})*");
    private static final Pattern SEPARATORS = Pattern.compile("[,;\\s\\p{Z}،؛，、；]+");

    private CommentTranslatePolicy() { }

    static String language(String value) {
        if (value == null) return "";
        String tag = value.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (tag.length() < 2 || tag.length() > 63) return "";
        if (tag.length() != 2 && !TAG.matcher(tag).matches()) return "";
        int separator = tag.indexOf('-');
        String primary = separator < 0 ? tag : tag.substring(0, separator);
        Map<String, String> codes = primary.length() == 2 ? Iso2.CODES : Iso3.CODES;
        return codes.getOrDefault(primary, "");
    }

    static Set<String> exclusions(String input) {
        if (input == null || input.isEmpty()) return Collections.emptySet();
        Set<String> result = new LinkedHashSet<>();
        for (String token : SEPARATORS.split(input)) {
            String language = language(token);
            if (!language.isEmpty()) result.add(language);
        }
        return Collections.unmodifiableSet(result);
    }

    /** Keep original tags and unrecognized input when changing one check mark in the picker. */
    static String withSelection(String input, String code, boolean selected) {
        String old = input == null ? "" : input;
        String iso = language(code);
        if (iso.isEmpty()) return old;
        StringBuilder kept = new StringBuilder();
        boolean found = false;
        for (String token : SEPARATORS.split(old)) {
            if (token.isEmpty()) continue;
            if (iso.equals(language(token))) {
                if (selected) return old;
                found = true;
                continue;
            }
            if (kept.length() > 0) kept.append(", ");
            kept.append(token);
        }
        if (!selected) return found ? kept.toString() : old;
        return kept.length() == 0 ? iso : old.trim() + ", " + iso;
    }

    static boolean eligible(String source, String app, Set<String> excluded) {
        String from = language(source);
        String to = language(app);
        return !from.isEmpty() && !to.isEmpty() && !from.equals(to) && !excluded.contains(from);
    }

    /** TikTok's app-wide switch has no per-language exclusions. Keep such requests per cell. */
    static boolean canUseNativeSwitch(boolean active, Set<String> excluded) {
        return active && excluded.isEmpty();
    }

    /** The settings screen reports ignored input rather than silently accepting a typo. */
    static String invalidCodes(String input) {
        if (input == null || input.isEmpty()) return "";
        Set<String> invalid = new LinkedHashSet<>();
        for (String token : SEPARATORS.split(input)) {
            if (token.isEmpty() || !language(token).isEmpty()) continue;
            invalid.add(token.length() <= 32 ? token : token.substring(0, 31) + "…");
            if (invalid.size() == 4) break;
        }
        return String.join(", ", invalid);
    }

    static String languageNames(String input, Locale locale) {
        StringBuilder names = new StringBuilder();
        for (String code : exclusions(input)) {
            if (names.length() > 0) names.append(" · ");
            names.append(new Locale(code).getDisplayLanguage(locale));
        }
        return names.toString();
    }

    static int rate(int value) { return Math.max(1, Math.min(5, value)); }

    static String key(String id, String target) {
        if (id == null || id.trim().isEmpty() || language(target).isEmpty()) return "";
        return id + '\0' + target.trim().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    // Most cells use two letters. Do not query every ISO-639-2 code at startup.
    private static final class Iso2 {
        static final Map<String, String> CODES = new HashMap<>();
        static {
            for (String code : Locale.getISOLanguages()) CODES.put(code, code);
            CODES.put("in", "id"); CODES.put("id", "id");
            CODES.put("iw", "he"); CODES.put("he", "he");
            CODES.put("ji", "yi"); CODES.put("yi", "yi");
        }
    }

    private static final class Iso3 {
        static final Map<String, String> CODES = new HashMap<>();
        static {
            for (Map.Entry<String, String> language : Iso2.CODES.entrySet()) {
                try { CODES.put(new Locale(language.getKey()).getISO3Language(), language.getValue()); }
                catch (java.util.MissingResourceException ignored) { }
            }
        }
    }

    /**
     * At most capacity IDs are remembered for ttlMs. A full table skips new IDs rather than
     * evicting protection for recently attempted IDs. All times are elapsedRealtime millis.
     * Spacing is strictly greater than 1000/N, including the ends of a one-second window.
     */
    static final class Gate {
        private final int capacity;
        private final long ttlMs;
        private final LinkedHashMap<String, Long> attempts = new LinkedHashMap<>();
        private long nextDispatch;
        private long lastDispatch = -1;

        Gate(int capacity, long ttlMs) {
            if (capacity < 1 || ttlMs < 1) throw new IllegalArgumentException("Invalid gate bounds");
            this.capacity = capacity;
            this.ttlMs = ttlMs;
        }

        synchronized boolean seen(String key, long now) {
            expire(now);
            return key.isEmpty() || attempts.containsKey(key) || attempts.size() >= capacity;
        }

        synchronized long delay(long now) { return Math.max(0, nextDispatch - now); }

        synchronized long delay(long now, int perSecond) {
            long limit = lastDispatch < 0 ? nextDispatch
                    : Math.max(nextDispatch, lastDispatch + 1000 / rate(perSecond) + 1);
            return Math.max(0, limit - now);
        }

        synchronized boolean acquire(String key, long now, int perSecond) {
            if (seen(key, now) || delay(now, perSecond) > 0) return false;
            attempts.put(key, now);
            lastDispatch = now;
            nextDispatch = now + 1000 / rate(perSecond) + 1;
            return true;
        }

        synchronized void remember(String key, long now) {
            expire(now);
            if (!key.isEmpty() && (attempts.containsKey(key) || attempts.size() < capacity)) {
                // Refreshing an existing entry must preserve timestamp order for expiry.
                attempts.remove(key);
                attempts.put(key, now);
            }
        }

        private void expire(long now) {
            Iterator<Map.Entry<String, Long>> iterator = attempts.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, Long> entry = iterator.next();
                if (now - entry.getValue() < ttlMs) break;
                iterator.remove();
            }
        }
    }
}
