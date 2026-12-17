package com.golda.patchertiktok;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RegionsTest {
    @Test public void searchUsesLocalizedAndEnglishNamesAndRanksExactCodesFirst() {
        java.util.List<LocalizedChoice> countries = Regions.countries(java.util.Locale.forLanguageTag("ru-RU"));
        java.util.List<LocalizedChoice> results = new java.util.ArrayList<>();
        assertEquals(Regions.all().size(), countries.size());
        for (String query : new String[]{"франция", "FRANCE", "  fr  "}) {
            LocalizedChoice.filter(countries, query, false, results);
            assertEquals("fr", results.get(0).iso);
        }
        LocalizedChoice.filter(countries, "US", false, results);
        assertEquals("us", results.get(0).iso);
        LocalizedChoice.filter(countries, "zzzzzz", false, results);
        assertTrue(results.isEmpty());
        LocalizedChoice.filter(countries, "", false, results);
        assertEquals(countries, results);
    }

    @Test public void localizedCountrySearchAcceptsAccentsAndNonLatinScripts() {
        java.util.List<LocalizedChoice> results = new java.util.ArrayList<>();
        LocalizedChoice.filter(Regions.countries(java.util.Locale.FRENCH), "etats unis", false, results);
        assertEquals("us", results.get(0).iso);
        LocalizedChoice.filter(Regions.countries(java.util.Locale.CHINESE), "日本", false, results);
        assertEquals("jp", results.get(0).iso);
        LocalizedChoice.filter(Regions.countries(java.util.Locale.forLanguageTag("ar")), "المانيا", false, results);
        assertEquals("de", results.get(0).iso);
    }

    @Test
    public void tableIsWellFormed() {
        assertTrue(Regions.all().size() > 150);
        for (Regions.Region region : Regions.all()) {
            assertTrue(region.iso, region.iso.matches("[a-z]{2}"));
            assertTrue(region.iso, region.operator.matches("[0-9]{5,6}"));
        }
    }

    @Test
    public void germanyUsesTelekom() {
        Regions.Region germany = Regions.find("de");
        assertNotNull(germany);
        assertEquals("262", germany.mcc());
        assertEquals("01", germany.mnc());
    }

    @Test
    public void unknownRegionIsDisabled() {
        assertEquals("", Regions.normalize("zz"));
        assertEquals("us", Regions.normalize(" US "));
    }
}
