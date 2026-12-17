package com.golda.patchertiktok;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The user's own feed filter: words or #hashtags, @authors, minimum likes and views, countries.
 * Pure logic, so the matching can be tested without TikTok.
 */
final class FilterRules {
    static final FilterRules NONE = new FilterRules(Collections.emptySet(), Collections.emptySet(), 0, 0, Collections.emptySet());

    private final String[] words;
    private final Set<String> exactTags;
    private final Set<String> authors;
    final long minLikes;
    final long minViews;
    /** Lower-case ISO codes excluded for either the creator or the video (#20). */
    private final Set<String> countries;

    private FilterRules(Set<String> words, Set<String> authors, long minLikes, long minViews, Set<String> countries) {
        this.words = words.toArray(new String[0]);
        Set<String> tags = null;
        for (String word : this.words) {
            if (word.charAt(0) != '#') continue;
            if (tags == null) tags = new HashSet<>();
            tags.add(word.substring(1));
        }
        this.exactTags = tags == null ? Collections.emptySet() : tags;
        this.authors = authors;
        this.minLikes = minLikes;
        this.minViews = minViews;
        this.countries = countries;
    }

    /** Entries are separated by commas or new lines; case does not matter. */
    static FilterRules parse(String words, String authors, long minLikes, long minViews) {
        return parse(words, authors, minLikes, minViews, null);
    }

    /** Countries are two-letter codes, separated the same way; anything else is ignored. */
    static FilterRules parse(String words, String authors, long minLikes, long minViews, String countries) {
        Set<String> codes = countryCodes(countries);
        Set<String> terms = split(words, false);
        Set<String> names = split(authors, true);
        if (terms.isEmpty() && names.isEmpty() && codes.isEmpty() && minLikes <= 0 && minViews <= 0) return NONE;
        return new FilterRules(terms, names, Math.max(0, minLikes), Math.max(0, minViews), codes);
    }

    static Set<String> countryCodes(String countries) {
        Set<String> codes = split(countries, false);
        if (!codes.isEmpty()) codes.removeIf(code -> !RegionFlag.valid(code));
        return codes;
    }

    boolean isEmpty() {
        return words.length == 0 && authors.isEmpty() && minLikes == 0 && minViews == 0 && countries.isEmpty();
    }

    boolean hasCountries() { return !countries.isEmpty(); }
    boolean hasAuthors() { return !authors.isEmpty(); }
    boolean hasWords() { return words.length != 0; }

    boolean hidesLikes(long value) { return value >= 0 && value < minLikes; }
    boolean hidesViews(long value) { return value >= 0 && value < minViews; }
    boolean hidesAuthor(String value) { return hasAuthors() && authors.contains(normalize(value)); }

    /** Whether this region is on the list. An unknown region is not judged: the video stays. */
    boolean hidesCountry(String region) {
        return !countries.isEmpty() && region != null && countries.contains(region.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * A plain word hides videos whose description or hashtags contain it; "#tag" matches only that
     * hashtag. Statistics below zero mean TikTok did not send them, and are not judged.
     */
    boolean hides(String description, List<String> hashtags, String username, String nickname, long likes, long views) {
        if (hidesLikes(likes) || hidesViews(views) || hidesAuthor(username) || hidesAuthor(nickname)) return true;
        if (!hasWords()) return false;
        if (hidesDescription(description)) return true;
        if (hashtags != null) for (String tag : hashtags) if (hidesHashtag(tag)) return true;
        return false;
    }

    boolean hidesDescription(String description) {
        String text = normalize(description);
        for (String word : words) {
            if (word.charAt(0) == '#' ? containsWord(text, word) : text.contains(word)) return true;
        }
        return false;
    }

    /** A tag is read once from the post. Never copy or normalize the whole collection. */
    boolean hidesHashtag(String value) {
        String tag = stripPrefix(normalize(value), '#');
        if (tag.isEmpty()) return false;
        if (exactTags.contains(tag)) return true;
        for (String word : words) if (word.charAt(0) != '#' && tag.contains(word)) return true;
        return false;
    }

    private static boolean containsWord(String text, String hashtag) {
        int from = 0;
        while (true) {
            int at = text.indexOf(hashtag, from);
            if (at < 0) return false;
            int end = at + hashtag.length();
            if (end == text.length() || !Character.isLetterOrDigit(text.charAt(end)) && text.charAt(end) != '_') return true;
            from = at + 1;
        }
    }

    private static Set<String> split(String value, boolean author) {
        if (value == null || value.trim().isEmpty()) return Collections.emptySet();
        Set<String> entries = new LinkedHashSet<>();
        for (String part : value.split("[,،，、\\r\\n\\u2028\\u2029]+")) {
            String entry = normalize(part);
            if (author) entry = stripPrefix(entry, '@');
            if (!entry.isEmpty() && !"#".equals(entry)) entries.add(entry);
        }
        return entries;
    }

    private static String stripPrefix(String value, char prefix) {
        return value.length() > 0 && value.charAt(0) == prefix ? value.substring(1) : value;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
