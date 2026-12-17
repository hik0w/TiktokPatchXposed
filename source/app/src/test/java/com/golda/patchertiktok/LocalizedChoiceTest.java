package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class LocalizedChoiceTest {
    @Test public void searchFindsLocalEnglishAndNativeNamesAndExactCodes() {
        List<LocalizedChoice> index = LocalizedChoice.languages(Locale.forLanguageTag("ru-RU"));
        List<LocalizedChoice> visible = new ArrayList<>();
        for (String query : new String[]{"немецкий", "German", "deutsch", " DE ", "deu", "de_AT"}) {
            LocalizedChoice.filter(index, query, true, visible);
            assertFalse(query, visible.isEmpty());
            assertEquals(query, "de", visible.get(0).iso);
        }
        for (String[] pair : new String[][]{{"iw","he"},{"in","id"},{"ji","yi"},{"UK","uk"},{"rus","ru"},
                {"fR-ca","fr"},{"日本語","ja"},{"portugues","pt"},{"عربي","ar"}}) {
            LocalizedChoice.filter(index, pair[0], true, visible);
            assertFalse(pair[0], visible.isEmpty());
            assertEquals(pair[0], pair[1], visible.get(0).iso);
        }
        LocalizedChoice.filter(index, "zzzzzz", true, visible);
        assertTrue(visible.isEmpty());
        LocalizedChoice.filter(index, "", true, visible);
        assertEquals(index, visible);
    }

    @Test public void allInterfaceLanguagesHaveTheSameChoicesAndNoDuplicateAliases() {
        Set<String> all = new HashSet<>();
        for (String code : Locale.getISOLanguages()) all.add(CommentTranslatePolicy.language(code));
        all.remove("");
        assertTrue(all.size() > 150);
        for (String lang : I18n.tables().keySet()) {
            List<LocalizedChoice> index = LocalizedChoice.languages(Locale.forLanguageTag(lang));
            Set<String> seen = new HashSet<>();
            for (LocalizedChoice choice : index) {
                assertTrue(lang + " " + choice.iso, seen.add(choice.iso));
                assertFalse(lang, choice.label.trim().isEmpty());
            }
            assertEquals(lang, all, seen);
        }
    }

    @Test public void checkedRowsStartOnTopAndStayPutUntilTheNextVisit() {
        List<LocalizedChoice> original = LocalizedChoice.languages(Locale.ENGLISH);
        Set<String> chosen = new HashSet<>(Arrays.asList("uk", "fr"));
        List<LocalizedChoice> ordered = LocalizedChoice.selectedFirst(original, chosen);
        assertEquals("fr", ordered.get(0).iso);
        assertEquals("uk", ordered.get(1).iso);
        assertSame(original.get(0), ordered.get(2));
        chosen.clear();
        assertSame(original, LocalizedChoice.selectedFirst(original, chosen));
        assertEquals("fr", ordered.get(0).iso);
        assertEquals(original.size(), new HashSet<>(ordered).size());
    }
}
