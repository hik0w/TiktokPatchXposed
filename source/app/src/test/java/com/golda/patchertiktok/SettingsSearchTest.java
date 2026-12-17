package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import com.golda.patchertiktok.I18n.S;

import java.util.HashSet;
import java.util.Set;

public class SettingsSearchTest {
    @Test public void combinesPartialWordsAcrossFieldsInEitherOrder() {
        SettingsSearch photos = new SettingsSearch(Prefs.HIDE_PHOTOS, "Скрыть фотопосты", "Только в рекомендациях", "Лента");
        assertTrue(photos.matches(SettingsSearch.terms("  ЛЕНТ  карус  ")));
        assertTrue(photos.matches(SettingsSearch.terms("слайдшоу рекоме")));
        assertTrue(photos.matches(SettingsSearch.terms("photo-mode")));
        assertFalse(photos.matches(SettingsSearch.terms("фото загрузки")));
    }

    @Test public void matchesCommonNamesForExistingSettings() {
        assertTrue(new SettingsSearch(Prefs.AUTHOR_REGION, "Страна автора").matches(SettingsSearch.terms("флаг")));
        assertTrue(new SettingsSearch(Prefs.FILTER_LANGUAGE, "").matches(SettingsSearch.terms("скрыть языки рекомендации")));
        assertTrue(new SettingsSearch(Prefs.AB_LAB, "").matches(SettingsSearch.terms("разработчик")));
        assertTrue(new SettingsSearch(Prefs.AB_LAB, "").matches(SettingsSearch.terms("ab flags")));
        assertTrue(new SettingsSearch(Prefs.SEEKBAR, "Seek bar").matches(SettingsSearch.terms("перемотка")));
        assertTrue(new SettingsSearch(Prefs.EXACT_TIME, "Точное время").matches(SettingsSearch.terms("дата секунд")));
        assertTrue(new SettingsSearch(Prefs.BURN_IN, "Защита экрана").matches(SettingsSearch.terms("OLED")));
        assertTrue(new SettingsSearch(Prefs.READ_ALL, "Прочитать всё").matches(SettingsSearch.terms("прочитать все")));
        assertTrue(new SettingsSearch("dummy", "ВСЕ").matches(SettingsSearch.terms("всё")));
    }

    @Test public void searchesNavigationBySymbolOrMeaningWithoutMatchingOtherTabs() {
        SettingsSearch create = new SettingsSearch(Prefs.HIDE_CREATE_TAB, "Скрыть кнопку «+»");
        SettingsSearch friends = new SettingsSearch(Prefs.HIDE_FRIENDS_TAB, "Скрыть вкладку «Друзья»");
        for (String query : new String[]{"+", "＋", "кнопка +", "плюс", "скрыть создать", "hide create"}) {
            assertTrue(query, create.matches(SettingsSearch.terms(query)));
            assertFalse(query, friends.matches(SettingsSearch.terms(query)));
        }
        assertTrue(friends.matches(SettingsSearch.terms("friends tab")));
        assertTrue(friends.matches(SettingsSearch.terms("друзья нижняя")));
        assertTrue(new SettingsSearch(Prefs.DIM_TOP_BAR).matches(SettingsSearch.terms("верхняя панель")));
        assertFalse(new SettingsSearch(Prefs.DIM_BOTTOM_BAR).matches(SettingsSearch.terms("верхняя панель")));
        assertTrue(new SettingsSearch(Prefs.NEW_PROFILE).matches(SettingsSearch.terms("пропадают подписки")));
    }

    @Test public void extraRowsAreSearchableInTheirOwnRight() {
        assertTrue(SettingsSearch.extra(S.FONT, S.SECTION_INTERFACE).matches(SettingsSearch.terms("typeface")));
        assertFalse(new SettingsSearch(Prefs.AMOLED, "AMOLED").matches(SettingsSearch.terms("typeface")));
        assertTrue(SettingsSearch.extra(S.SPEEDS, S.SECTION_PLAYBACK).matches(SettingsSearch.terms("speeds")));
        assertTrue(SettingsSearch.extra(S.OVERLAY_OPACITY, S.SECTION_INTERFACE).matches(SettingsSearch.terms("прозрачность")));
        assertFalse(new SettingsSearch(Prefs.BURN_IN, "OLED").matches(SettingsSearch.terms("прозрачность")));
        assertTrue(SettingsSearch.extra(S.HIDE_PARTS, S.SECTION_INTERFACE).matches(SettingsSearch.terms("скрытые элементы")));
        assertTrue(SettingsSearch.extra(S.BACKUP_IMPORT, S.MORE).matches(SettingsSearch.terms("импорт настро")));
        assertFalse(SettingsSearch.extra(S.BACKUP_EXPORT, S.MORE).matches(SettingsSearch.terms("импорт")));
        assertTrue(SettingsSearch.extra(S.STATUS_TITLE, S.MORE).matches(SettingsSearch.terms("диагностика")));
        assertTrue(SettingsSearch.extra(S.TRANSLATE_EXCLUDE, S.SECTION_SOCIAL)
                .matches(SettingsSearch.terms("не переводить комментарии")));
        assertTrue(SettingsSearch.extra(S.OLD_AGE, S.SECTION_FEED).matches(SettingsSearch.terms("не старше")));
        assertTrue(SettingsSearch.extra(S.OLD_AGE, S.SECTION_FEED).matches(SettingsSearch.terms("age limit")));
    }

    @Test public void childrenHaveDistinctOwnersAndLabels() {
        Set<S> seen = new HashSet<>();
        for (String parent : new String[]{Prefs.EXACT_TIME, Prefs.REMEMBER_SPEED, Prefs.AMOLED, Prefs.ACCENT,
                Prefs.BURN_IN, Prefs.QUALITY_PICKER, Prefs.FILTER_LANGUAGE, Prefs.CUSTOM_FILTER, Prefs.OLD_VIDEOS, Prefs.HD_UPLOAD,
                Prefs.PREFER_H264, Prefs.AB_LAB, Prefs.AUTO_TRANSLATE, Prefs.FEED_REGION_OWN, Prefs.AUTO_STREAK}) {
            S[] rows = SettingsSearch.related(parent);
            assertTrue(parent, rows.length > 0);
            for (S row : rows) {
                assertTrue(row.name(), seen.add(row));
                assertFalse(I18n.get(row).trim().isEmpty());
            }
        }
        assertTrue(seen.contains(S.REFRESH_RATE));
        assertEquals(0, SettingsSearch.related(Prefs.HIDE_PHOTOS).length);
    }

    @Test public void onlyActualDependenciesLeadToAnotherSetting() {
        for (String parent : new String[]{Prefs.EXACT_TIME, Prefs.ACCENT, Prefs.BURN_IN, Prefs.FILTER_LANGUAGE, Prefs.CUSTOM_FILTER,
                Prefs.OLD_VIDEOS, Prefs.HD_UPLOAD, Prefs.AB_LAB, Prefs.AUTO_TRANSLATE, Prefs.AUTO_STREAK}) {
            boolean previous = Prefs.on(parent);
            try {
                Prefs.set(parent, false);
                for (S child : SettingsSearch.related(parent)) {
                    if (child == S.HIDE_PARTS || child == S.OVERLAY_OPACITY || child == S.REFRESH_RATE) {
                        assertNull(child.name(), SettingsSearch.prerequisite(child));
                    } else {
                        assertNotNull(child.name(), SettingsSearch.prerequisite(child));
                    }
                }
                assertFalse("a search may not switch anything on", Prefs.on(parent));
                Prefs.set(parent, true);
                for (S child : SettingsSearch.related(parent)) assertNull(child.name(), SettingsSearch.prerequisite(child));
            } finally { Prefs.set(parent, previous); }
        }
        for (S child : new S[]{S.SPEEDS, S.FONT, S.DL_PLACE, S.QUALITY_WIFI, S.QUALITY_MOBILE}) {
            assertNull(child.name(), SettingsSearch.prerequisite(child));
        }
    }

    @Test public void regionSearchFollowsTheFirstVisiblePrerequisite() {
        String oldRegion = Prefs.region();
        boolean oldOwn = Prefs.on(Prefs.FEED_REGION_OWN);
        try {
            Prefs.setRegion("");
            Prefs.set(Prefs.FEED_REGION_OWN, false);
            assertEquals(S.REGION, SettingsSearch.prerequisite(S.FEED_REGION));
            assertEquals(S.REGION, SettingsSearch.prerequisite(S.REGION_LANGUAGE));
            assertNull(SettingsSearch.prerequisite(S.FILTER_LANGUAGE));
            assertEquals(S.REGION, SettingsSearch.prerequisite(S.FEED_REGION_OWN));
            Prefs.setRegion("fr");
            assertEquals(S.FEED_REGION_OWN, SettingsSearch.prerequisite(S.FEED_REGION));
            assertNull(SettingsSearch.prerequisite(S.REGION_LANGUAGE));
            assertNull(SettingsSearch.prerequisite(S.FILTER_LANGUAGE));
            Prefs.set(Prefs.FEED_REGION_OWN, true);
            assertNull(SettingsSearch.prerequisite(S.FEED_REGION));
        } finally {
            Prefs.setRegion(oldRegion);
            Prefs.set(Prefs.FEED_REGION_OWN, oldOwn);
        }
    }

    @Test public void hintsUseCurrentMenuNamesInEveryTranslation() {
        try {
            for (String language : I18n.tables().keySet()) {
                I18n.use(java.util.Locale.forLanguageTag(language));
                assertEquals("", SettingsSearch.prerequisiteHint(null));
                assertEquals(I18n.get(S.SEARCH_REGION_FIRST), SettingsSearch.prerequisiteHint(S.REGION));
                for (S parent : new S[]{S.OLD_VIDEOS, S.AUTO_TRANSLATE, S.FEED_REGION_OWN, S.CUSTOM_FILTER}) {
                    String hint = SettingsSearch.prerequisiteHint(parent);
                    assertTrue(language, hint.contains(I18n.get(parent)));
                    assertFalse(language, hint.contains("%s"));
                }
            }
        } finally { I18n.use(java.util.Locale.ENGLISH); }
    }

    @Test public void findsTranslatedLabelsWithoutAKeyboardForEveryLanguage() {
        String[][] cases = {{"Qualité de lecture", "qualite"}, {"Região", "regiao"},
                {"Einstellungen für dich", "fur"}, {"Prędkość", "predkosc"},
                {"Çift dokunmayı kapat", "cift dokunmayi"}, {"Vídeos", "vi\u0301deos"},
                {"إخفاء الصُّور", "اخفاء الصور"}, {"Налаштування стрічки", "стрічки"},
                {"По Wi‑Fi", "wi-fi"}, {"ожидание", "ожида"},
                {"Größe", "grosse"}, {"Cœur", "coeur"}, {"зв’язок", "звязок"},
                {"об'єкт", "обʼєкт"}, {"H.٢٦٤", "h 264"}, {"3×", "３"}};
        for (String[] pair : cases) {
            assertTrue(pair[0], new SettingsSearch("other", pair[0]).matches(SettingsSearch.terms(pair[1])));
        }
        assertFalse(new SettingsSearch("other", "їжа").matches(SettingsSearch.terms("іжа")));
    }

    @Test public void respectsNonLatinScriptsAndIgnoresEmptyInput() {
        SettingsSearch search = new SettingsSearch("other", "搜索设置", "إعدادات التعديل", "İçerik", null);
        assertTrue(search.matches(SettingsSearch.terms("搜索")));
        assertTrue(search.matches(SettingsSearch.terms("التعديل")));
        assertTrue(search.matches(SettingsSearch.terms("içerik")));
        assertFalse(search.matches(SettingsSearch.terms(" —  … ")));
        assertFalse(search.matches(SettingsSearch.terms(null)));
    }
}
