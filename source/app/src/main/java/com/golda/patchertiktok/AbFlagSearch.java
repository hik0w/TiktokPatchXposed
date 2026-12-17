package com.golda.patchertiktok;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Collection;
import java.util.SortedMap;
import java.util.TreeSet;

/** A snapshot for one query. Reading, sorting and searching the catalogue never needs a View. */
final class AbFlagSearch {
    static final int CAP = 200;

    static final class Hit {
        final String key, description, original, read, module, custom;
        final char kind;

        Hit(String key, String description, char kind, String original, String read, String module, String custom) {
            this.key = key;
            this.description = description;
            this.kind = kind;
            this.original = original;
            this.read = read;
            this.module = module;
            this.custom = custom;
        }
    }

    final List<Hit> hits = new ArrayList<>();
    private final String labelQuery;
    private final String[] words;
    private final int limit;
    private final AbLabCatalog.TitleQuery generated;
    final int total, seen, changed;
    boolean capped;

    AbFlagSearch(Map<String, String> catalogue, Map<String, String> observed, Map<String, String> module,
                 Map<String, String> overrides, Locale locale, int filter, String query, boolean inValues) {
        this(catalogue, observed, module, overrides, locale, filter, query, inValues, Collections.emptySet(), CAP);
    }

    AbFlagSearch(Map<String, String> catalogue, Map<String, String> observed, Map<String, String> module,
                 Map<String, String> overrides, Locale locale, int filter, String query, boolean inValues,
                 Set<String> pins, int limit) {
        this.limit = Math.max(CAP, limit);
        // The large, immutable registry is already sorted. Only count extra keys for the summary.
        List<String> extra = new ArrayList<>();
        for (String key : observed.keySet()) if (!catalogue.containsKey(key)) extra.add(key);
        for (String key : module.keySet()) if (!catalogue.containsKey(key) && !observed.containsKey(key)) extra.add(key);
        for (String key : overrides.keySet()) {
            if (!catalogue.containsKey(key) && !observed.containsKey(key) && !module.containsKey(key)) extra.add(key);
        }
        total = catalogue.size() + extra.size();
        seen = observed.size();
        changed = overrides.size();
        String literal = query.trim();
        String q = literal.toLowerCase(Locale.ROOT);
        // Only human-facing speed labels use ×. Keep raw key and value comparisons literal.
        labelQuery = q.replace("2×", "2x").replace("3×", "3x").replace('ё', 'е');
        words = labelQuery.indexOf(' ') < 0 ? null : labelQuery.split("\\s+");
        // A query in Featured also searches the rest of the catalogue.
        int selected = filter == 0 && !q.isEmpty() ? 1 : filter;
        generated = q.isEmpty() ? null : new AbLabCatalog.TitleQuery(q, locale);
        Collection<String> keys;
        if (selected == 0) {
            keys = new LinkedHashSet<>(pins);
            keys.addAll(AbLabCatalog.featured().keySet());
        } else if (selected == 2 || selected == 3 || selected == 4) {
            keys = new TreeSet<>((selected == 2 ? overrides : selected == 3 ? module : observed).keySet());
        } else if (extra.isEmpty() && catalogue instanceof SortedMap
                && ((SortedMap<?, ?>) catalogue).comparator() == null) {
            keys = catalogue.keySet();
        } else {
            // The common case is a sorted registry followed by a few newly observed keys.
            // Sorting an array of references avoids building 20,000 tree nodes per keystroke.
            List<String> all = new ArrayList<>(total);
            all.addAll(catalogue.keySet());
            all.addAll(extra);
            Collections.sort(all);
            keys = all;
        }
        // Keep exact, case-sensitive matches ahead of substrings even beyond the first page.
        if (!q.isEmpty()) {
            if (keys.contains(literal)) add(literal, catalogue.get(literal), observed.get(literal), module.get(literal),
                    overrides.get(literal), locale, selected, q, inValues);
            for (String key : keys) {
                if (Thread.currentThread().isInterrupted() || capped) return;
                if (!key.equals(literal) && key.equalsIgnoreCase(literal)) {
                    add(key, catalogue.get(key), observed.get(key), module.get(key), overrides.get(key),
                            locale, selected, q, inValues);
                }
            }
        }
        for (String key : keys) {
            if (Thread.currentThread().isInterrupted() || capped) return;
            if (!q.isEmpty() && key.equalsIgnoreCase(literal)) continue;
            add(key, catalogue.get(key), observed.get(key), module.get(key), overrides.get(key),
                    locale, selected, q, inValues);
        }
    }

    private boolean matchesTitle(String key, String description, String q) {
        String title = description.toLowerCase(Locale.ROOT);
        if (!AbLabCatalog.isFeatured(key)) return title.contains(q);
        title = title.replace('ё', 'е');
        String shortTitle = AbLabCatalog.shortLabel(key, description).toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (title.contains(labelQuery) || shortTitle.contains(labelQuery)) return true;
        if (words == null) return false;
        for (String word : words) if (!title.contains(word) && !shortTitle.contains(word)) return false;
        return true;
    }

    private void add(String key, String original, String read, String module, String custom,
                     Locale locale, int filter, String q, boolean inValues) {
        // A module constant can be an integer even when the real getter is boolean.
        String active = read != null ? read : original != null ? original : custom != null ? custom : module;
        if (active == null) return; // A bookmark alone must never create a flag.
        char kind = AbLab.typeOf(active);
        if (!matches(filter, key, kind, custom != null, module != null, read != null)) return;
        boolean direct = q.isEmpty() || AbLabCatalog.containsText(key, q)
                || (inValues && (AbLabCatalog.valueContains(custom, q) || AbLabCatalog.valueContains(read, q)
                || AbLabCatalog.valueContains(module, q) || AbLabCatalog.valueContains(original, q)));
        if (!direct && !AbLabCatalog.isFeatured(key) && !generated.possible(key)) return;
        String description = AbLabCatalog.describe(key, locale);
        if (!direct && !matchesTitle(key, description, q)) return;
        if (hits.size() == limit) {
            capped = true;
            return;
        }
        hits.add(new Hit(key, description, kind, original, read, module, custom));
    }

    private static boolean matches(int filter, String key, char kind, boolean isCustom, boolean isMod, boolean isRead) {
        switch (filter) {
            case 0: return true; // Pre-filtered to available bookmarks and curated entries.
            case 2: return isCustom;
            case 3: return isMod;
            case 4: return isRead;
            case 5: return kind == 'Z';
            case 6: return kind == 'I' || kind == 'J' || kind == 'F' || kind == 'D';
            case 7: return kind == 'S';
            case 8: return kind == 'O';
            default: return true;
        }
    }
}
