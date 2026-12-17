package com.golda.patchertiktok;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class I18nTest {
    @Test public void descriptionsPointToTheActualProfileMenuInEveryLocale() throws Exception {
        java.nio.file.Path resources = java.nio.file.Paths.get("src", "main", "res");
        Map<String, String[]> tables = I18n.tables();
        for (String code : new String[]{"en", "ru", "uk", "be", "de", "es", "pt", "fr", "it", "pl", "tr", "id", "ar", "zh"}) {
            String folder = "en".equals(code) ? "values" : "values-" + ("id".equals(code) ? "in" : code);
            String xml = new String(java.nio.file.Files.readAllBytes(resources.resolve(folder).resolve("strings.xml")),
                    java.nio.charset.StandardCharsets.UTF_8);
            String menu = tables.get("be".equals(code) ? "ru" : code)[I18n.S.MOD_SETTINGS.ordinal()];
            assertTrue(code + " missing TikTok menu", xml.contains("☰"));
            assertTrue(code + " should point to " + menu, xml.indexOf(menu) > xml.indexOf("☰"));
        }
    }

    @Test
    public void everyTableHasEveryString() {
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(
                "en", "ru", "uk", "de", "es", "pt", "fr", "it", "pl", "tr", "id", "ar", "zh")),
                I18n.tables().keySet());
        for (Map.Entry<String, String[]> table : I18n.tables().entrySet()) {
            assertEquals(table.getKey(), I18n.S.values().length, table.getValue().length);
            for (String value : table.getValue()) assertFalse(table.getKey(), value.trim().isEmpty());
        }
    }

    private static final Pattern TOKENS = Pattern.compile("%(?:[0-9]+\\$)?[dfs]|\\{[a-zA-Z]+}");

    private static List<String> placeholders(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKENS.matcher(text);
        while (matcher.find()) tokens.add(matcher.group());
        Collections.sort(tokens);
        return tokens;
    }

    @Test public void allLanguagesKeepFormatArgumentsAndFileNameTokens() {
        Map<String, String[]> tables = I18n.tables();
        String[] english = tables.get("en");
        for (Map.Entry<String, String[]> entry : tables.entrySet()) {
            Locale locale = Locale.forLanguageTag(entry.getKey());
            for (I18n.S key : I18n.S.values()) {
                String text = entry.getValue()[key.ordinal()];
                String id = entry.getKey() + " " + key.name();
                assertEquals(id, text.trim(), text);
                assertEquals(id, placeholders(english[key.ordinal()]), placeholders(text));
                assertFalse(id, text.contains("\uFFFD"));
                assertFalse(id, text.indexOf(0) >= 0);
                if (text.indexOf('%') >= 0) {
                    assertFalse(id, String.format(locale, text, 7, 11, 42).trim().isEmpty());
                }
            }
        }
    }

    @Test public void regionalFormatsFollowTikTokEvenWhenTheLanguageTableStaysTheSame() {
        try {
            for (String tag : new String[]{"en-US", "en-IN", "fr-FR", "fr-CA", "ru-RU", "kk-KZ", "ar-EG"}) {
                Locale locale = Locale.forLanguageTag(tag);
                I18n.use(locale);
                assertEquals(locale, I18n.locale());
                assertEquals(java.text.NumberFormat.getIntegerInstance(locale).format(1234567), ExactCounts.full(1234567));
            }
        } finally {
            I18n.use(Locale.ENGLISH);
        }
    }

    @Test public void localizedErrorsAndChatStatusDoNotReferToTheWrongAction() {
        for (String[] table : I18n.tables().values()) {
            assertFalse(table[I18n.S.STREAK_LOADING.ordinal()].equals(table[I18n.S.STREAK_RECIPIENTS_LOADING.ordinal()]));
            assertFalse(table[I18n.S.DL_FAILED.ordinal()].equals(table[I18n.S.FILE_SAVE_FAILED.ordinal()]));
            assertFalse(table[I18n.S.COPY_FAILED.ordinal()].equals(table[I18n.S.FILE_SAVE_FAILED.ordinal()]));
        }
    }

    @Test public void switchingLocaleRefreshesMenuAndSearchWithoutChangingSystemLocale() {
        Locale system = Locale.getDefault();
        try {
            for (Map.Entry<String, String[]> entry : I18n.tables().entrySet()) {
                I18n.use(Locale.forLanguageTag(entry.getKey()));
                for (I18n.S key : I18n.S.values()) assertEquals(key.name(), entry.getValue()[key.ordinal()], I18n.get(key));
                assertFalse(I18n.get(I18n.S.MOD_SETTINGS).equals(I18n.get(I18n.S.APP_NAME)));
                String label = I18n.get(I18n.S.HIDE_PHOTOS);
                org.junit.Assert.assertTrue(SettingsSearch.terms(label).length > 0);
                org.junit.Assert.assertTrue(new SettingsSearch(Prefs.HIDE_PHOTOS, label).matches(SettingsSearch.terms(label)));
            }
            I18n.use(Locale.forLanguageTag("ru-RU"));
            assertEquals("Настройки мода", I18n.get(I18n.S.MOD_SETTINGS));
            I18n.use(Locale.forLanguageTag("be-BY"));
            assertEquals("Настройки мода", I18n.get(I18n.S.MOD_SETTINGS));
            I18n.use(Locale.forLanguageTag("zh-Hans"));
            assertEquals("模组设置", I18n.get(I18n.S.MOD_SETTINGS));
            I18n.use(null);
            assertEquals("Mod settings", I18n.get(I18n.S.MOD_SETTINGS));
            assertEquals(system, Locale.getDefault());
        } finally {
            I18n.use(Locale.ENGLISH);
        }
    }

    @Test public void writtenUnitsFollowTheSelectedTableWhileNumbersKeepTheHostLocale() {
        try {
            for (String code : I18n.tables().keySet()) {
                Locale host = Locale.forLanguageTag(code);
                I18n.use(host);
                assertEquals(code, host, I18n.labelLocale());
            }
            for (String tag : new String[]{"kk-KZ", "be-BY", "ja-JP", "fr-CA", "fr-FR", "ar-EG", "zh-TW"}) {
                Locale host = Locale.forLanguageTag(tag);
                I18n.use(host);
                assertEquals(host, I18n.locale());
                Locale expected = tag.equals("ja-JP") ? Locale.ENGLISH
                        : tag.equals("be-BY") || tag.equals("kk-KZ") ? Locale.forLanguageTag("ru") : host;
                assertEquals(tag, expected, I18n.labelLocale());
            }
        } finally {
            I18n.use(Locale.ENGLISH);
        }
    }

    @Test
    public void arabicHasItsOwnTable() {
        I18n.use(Locale.forLanguageTag("ar"));
        assertEquals("حظر الإعلانات", I18n.get(I18n.S.ADS));
        I18n.use(Locale.ENGLISH);
    }

    @Test
    public void unknownLanguageFallsBackToEnglish() {
        I18n.use(Locale.forLanguageTag("ja"));
        assertEquals("Block ads", I18n.get(I18n.S.ADS));
        I18n.use(Locale.forLanguageTag("kk"));
        assertEquals("Блокировать рекламу", I18n.get(I18n.S.ADS));
        I18n.use(Locale.forLanguageTag("in"));
        assertEquals("Blokir iklan", I18n.get(I18n.S.ADS));
        I18n.use(Locale.ENGLISH);
    }
}
