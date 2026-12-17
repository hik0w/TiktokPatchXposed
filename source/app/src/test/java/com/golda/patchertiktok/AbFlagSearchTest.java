package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public class AbFlagSearchTest {
    private static final Map<String, String> EMPTY = Collections.emptyMap();

    @Test public void featuredOnlyUsesAvailableKeysAndShowsEachPinOnce() {
        Map<String, String> catalogue = new TreeMap<>();
        catalogue.put("feed_support_3x_speed", "Z:false");
        catalogue.put("camera_teleprompter_mode", "I:0");
        catalogue.put("other", "I:1");
        java.util.Set<String> pins = new java.util.LinkedHashSet<>(java.util.Arrays.asList(
                "other", "camera_teleprompter_mode", "missing"));
        AbFlagSearch result = new AbFlagSearch(catalogue, EMPTY, EMPTY, EMPTY, Locale.US, 0,
                "", false, pins, 200);
        assertEquals(3, result.hits.size());
        assertEquals("other", result.hits.get(0).key);
        assertEquals("camera_teleprompter_mode", result.hits.get(1).key);
        assertEquals("feed_support_3x_speed", result.hits.get(2).key);
        for (String query : new String[]{"телесуфлер", "камере телесуфлёр", "3× скорость"}) {
            assertEquals(query, 1, new AbFlagSearch(catalogue, EMPTY, EMPTY, EMPTY,
                    new Locale("ru"), 0, query, false).hits.size());
        }
    }

    @Test public void generatedLabelsAndCategoriesStillMatchWithoutFormattingTheEntireRegistry() {
        Map<String, String> catalogue = new java.util.HashMap<>();
        for (String key : new String[]{"tt_cmt_fastRender", "camera_post_save", "misc:AbTest-id", "dm_pinMessages",
                "feed_enable_playbackQuality_control", "ecom_store_badge", "fyp_recommend_type", "user_UI_layout"}) {
            catalogue.put(key, "Z:true");
        }
        for (Locale locale : new Locale[]{Locale.US, new Locale("ru")}) {
            for (String key : catalogue.keySet()) {
                String description = AbLabCatalog.describe(key, locale);
                String[] samples = {description, description.substring(0, Math.min(4, description.length())),
                        description.substring(description.length() / 2), "·", "profile", "ПРОФИЛЬ", "UI", "fast render"};
                for (String query : samples) {
                    String q = query.trim().toLowerCase(Locale.ROOT);
                    AbFlagSearch result = new AbFlagSearch(catalogue, EMPTY, EMPTY, EMPTY, locale, 1, query, false);
                    java.util.List<String> expected = new java.util.ArrayList<>();
                    for (String k : catalogue.keySet()) {
                        if (k.toLowerCase(Locale.ROOT).contains(q)
                                || AbLabCatalog.describe(k, locale).toLowerCase(Locale.ROOT).contains(q)) expected.add(k);
                    }
                    Collections.sort(expected);
                    java.util.List<String> actual = new java.util.ArrayList<>();
                    for (AbFlagSearch.Hit hit : result.hits) actual.add(hit.key);
                    assertEquals(locale + " " + query, expected, actual);
                }
            }
        }
    }

    @Test public void registryAndDynamicKeysMergeExactlyOnceInNaturalOrder() {
        Map<String, String> catalogue = new TreeMap<>(Collections.reverseOrder());
        catalogue.put("c", "Z:false");
        catalogue.put("b", "I:1");
        Map<String, String> read = new java.util.HashMap<>();
        read.put("d", "I:2");
        read.put("b", "I:3");
        Map<String, String> mod = new java.util.HashMap<>();
        mod.put("a", "Z:true");
        mod.put("d", "I:4");
        Map<String, String> custom = new java.util.HashMap<>(mod);
        custom.put("e", "S:new");
        AbFlagSearch result = new AbFlagSearch(catalogue, read, mod, custom, Locale.US, 1, "", false);
        assertEquals(5, result.total);
        assertEquals(5, result.hits.size());
        for (int i = 0; i < 5; i++) assertEquals(String.valueOf((char) ('a' + i)), result.hits.get(i).key);
    }

    @Test public void exactKeyCannotDisappearBehindTheResultLimit() {
        Map<String, String> catalogue = new TreeMap<>();
        for (int i = 0; i < 21_000; i++) catalogue.put("alpha_" + i + "_menu_label", "I:1");
        catalogue.put("menu_label", "S:Caption");
        AbFlagSearch result = new AbFlagSearch(catalogue, EMPTY, EMPTY, EMPTY, Locale.US, 0, "  MENU_LABEL ", false);
        assertEquals(21_001, result.total);
        assertEquals(AbFlagSearch.CAP, result.hits.size());
        assertTrue(result.capped);
        assertEquals("menu_label", result.hits.get(0).key);
        assertEquals('S', result.hits.get(0).kind);
        assertEquals(21_001, catalogue.size());
    }

    @Test public void mixedCaseExactKeysKeepTheirSpellingAndPriority() {
        Map<String, String> catalogue = new TreeMap<>();
        for (int i = 0; i < 250; i++) catalogue.put("a_" + i + "_menuLabel", "I:1");
        catalogue.put("menuLabel", "S:Title");
        catalogue.put("menuLABEL", "S:Alternate");
        AbFlagSearch result = new AbFlagSearch(catalogue, EMPTY, EMPTY, EMPTY, Locale.ROOT, 0,
                "  menuLabel ", false);
        assertEquals(252, result.total);
        assertEquals("menuLabel", result.hits.get(0).key);
        assertEquals("S:Title", result.hits.get(0).original);
        assertEquals("menuLABEL", result.hits.get(1).key);
        assertTrue(result.capped);
    }

    @Test public void oneKeyCanHaveFourDifferentSourcesWithoutFourRows() {
        Map<String, String> a = Collections.singletonMap("menu_label", "S:First");
        Map<String, String> b = Collections.singletonMap("menu_label", "S:Second");
        Map<String, String> c = Collections.singletonMap("menu_label", "S:Third");
        Map<String, String> d = Collections.singletonMap("menu_label", "S:Fourth");
        for (String value : new String[]{"first", "SECOND", "thiRD", "Fourth"}) {
            AbFlagSearch result = new AbFlagSearch(a, b, c, d, Locale.ROOT, 1, value, true);
            assertEquals(1, result.total);
            assertEquals(1, result.seen);
            assertEquals(1, result.changed);
            assertEquals(1, result.hits.size());
            assertEquals("S:Third", result.hits.get(0).module);
            assertFalse(result.capped);
            assertTrue(new AbFlagSearch(a, b, c, d, Locale.ROOT, 1, value, false).hits.isEmpty());
        }
    }

    @Test public void explicitFiltersStayInForceEvenWithAnExactMatch() {
        Map<String, String> raw = Collections.singletonMap("menu_label", "S:Header");
        for (int filter = 0; filter <= 8; filter++) {
            AbFlagSearch found = new AbFlagSearch(raw, EMPTY, EMPTY, EMPTY, Locale.US, filter, "menu_label", false);
            assertEquals("filter " + filter, filter == 0 || filter == 1 || filter == 7 ? 1 : 0, found.hits.size());
        }
    }

    @Test public void speedSymbolsFindBothCompactTitlesAndDetailOnlyMatches() {
        Map<String, String> flags = new TreeMap<>();
        flags.put("long_press_speed_up_enable", "Z:true");
        flags.put("long_press_speed_up_lock", "I:120");
        flags.put("feed_support_3x_speed", "Z:false");
        for (Locale locale : new Locale[]{new Locale("ru"), Locale.US}) {
            for (String query : new String[]{"2x", "2X", "2×"}) {
                AbFlagSearch result = new AbFlagSearch(flags, EMPTY, EMPTY, EMPTY, locale, 0, query, false);
                assertEquals(locale + " " + query, 2, result.hits.size());
                assertEquals("long_press_speed_up_enable", result.hits.get(0).key);
                assertEquals("long_press_speed_up_lock", result.hits.get(1).key);
            }
            for (String query : new String[]{"3x", "3×"}) {
                AbFlagSearch result = new AbFlagSearch(flags, EMPTY, EMPTY, EMPTY, locale, 0, query, false);
                assertEquals(1, result.hits.size());
                assertEquals("feed_support_3x_speed", result.hits.get(0).key);
            }
        }
        // Looking for a literal multiplication sign in arbitrary values must not alias an x.
        assertTrue(new AbFlagSearch(Collections.singletonMap("sample_2x", "S:2x"),
                EMPTY, EMPTY, EMPTY, Locale.US, 1, "2×", true).hits.isEmpty());
    }

    @Test public void paymentFlagTitleMakesTheMeaningOfTheEnabledStateExplicit() {
        String key = "pipo_disable_quic_switch";
        String[] titles = {"Отключить QUIC для платежей", "Disable QUIC for payments"};
        int index = 0;
        for (Locale locale : new Locale[]{new Locale("ru"), Locale.US}) {
            String title = titles[index++];
            assertEquals(title, AbLabCatalog.shortLabel(key, AbLabCatalog.describe(key, locale)));
            AbFlagSearch result = new AbFlagSearch(Collections.singletonMap(key, "Z:false"),
                    EMPTY, EMPTY, EMPTY, locale, 0, title, false);
            assertEquals(1, result.hits.size());
            assertEquals(key, result.hits.get(0).key);
        }
    }

    @Test public void descriptionsAreSearchableInRussianAndTechnicalKeysAreCaseInsensitive() {
        Map<String, String> raw = Collections.singletonMap("feed_support_3x_speed", "Z:false");
        AbFlagSearch ru = new AbFlagSearch(raw, EMPTY, EMPTY, EMPTY, new Locale("ru"), 0, "СКОРОСТЬ", false);
        assertEquals(1, ru.hits.size());
        assertEquals(1, new AbFlagSearch(raw, EMPTY, EMPTY, EMPTY, new Locale("ru"), 0, "скорость 3×", false).hits.size());
        assertEquals(1, new AbFlagSearch(Collections.singletonMap("add_comments_to_favorites", "I:3"),
                EMPTY, EMPTY, EMPTY, new Locale("ru"), 0, "комментарии в избранном", false).hits.size());
        assertEquals(1, new AbFlagSearch(raw, EMPTY, EMPTY, EMPTY, new Locale("tr"), 0, "3X_SPEED", false).hits.size());
        assertTrue(new AbFlagSearch(raw, EMPTY, EMPTY, EMPTY, Locale.US, 1, "z:", true).hits.isEmpty());
    }
}
