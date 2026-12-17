package com.golda.patchertiktok;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Names and search text are resolved once on a worker, never when a list row is rebound. */
final class LocalizedChoice {
    final String iso, label;
    private final SettingsSearch match;

    LocalizedChoice(String iso, String label, String english, String nativeName) {
        this.iso = iso;
        this.label = label;
        match = new SettingsSearch("", iso, label, english, nativeName);
    }

    static List<LocalizedChoice> languages(Locale locale) {
        List<LocalizedChoice> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String code : Locale.getISOLanguages()) {
            String iso = CommentTranslatePolicy.language(code);
            if (iso.isEmpty() || !seen.add(iso)) continue;
            Locale language = new Locale(iso);
            String name = language.getDisplayLanguage(locale);
            if (name.isEmpty() || iso.equals(name)) name = language.getDisplayLanguage(Locale.ENGLISH);
            if (name.isEmpty()) name = iso;
            String title = name.substring(0, 1).toUpperCase(locale) + name.substring(1);
            result.add(new LocalizedChoice(iso, title, language.getDisplayLanguage(Locale.ENGLISH),
                    language.getDisplayLanguage(language)));
        }
        // Warm the three-letter aliases here instead of on the first three-character query.
        CommentTranslatePolicy.language("eng");
        return sorted(result, locale);
    }

    static List<LocalizedChoice> sorted(List<LocalizedChoice> result, Locale locale) {
        Collator collator = Collator.getInstance(locale);
        result.sort((a, b) -> collator.compare(a.label, b.label));
        return Collections.unmodifiableList(result);
    }

    /** Preserve alphabetical order within both groups and never mutate the shared index. */
    static List<LocalizedChoice> selectedFirst(List<LocalizedChoice> source, Set<String> chosen) {
        if (chosen.isEmpty()) return source;
        List<LocalizedChoice> ordered = new ArrayList<>(source.size());
        for (LocalizedChoice item : source) if (chosen.contains(item.iso)) ordered.add(item);
        for (LocalizedChoice item : source) if (!chosen.contains(item.iso)) ordered.add(item);
        return ordered;
    }

    /** Rank an exact ISO code above incidental matches such as "us" in "Australia". */
    static void filter(List<LocalizedChoice> source, String query, boolean languages, List<LocalizedChoice> result) {
        String[] terms = SettingsSearch.terms(query);
        result.clear();
        if (terms.length == 0) {
            result.addAll(source);
            return;
        }
        String exact = languages ? CommentTranslatePolicy.language(query) : terms.length == 1 ? terms[0] : "";
        for (LocalizedChoice item : source) {
            if (item.iso.equals(exact)) result.add(0, item);
            else if (item.match.matches(terms)) result.add(item);
        }
    }
}
