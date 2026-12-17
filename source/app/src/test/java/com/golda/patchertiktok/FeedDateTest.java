package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

public class FeedDateTest {
    private static final long NOW = 1_800_000_000_000L;

    @Test public void acceptsSecondsAndMillisecondsOnlyInRange() {
        assertEquals(NOW, FeedDate.millis(NOW / 1000, NOW));
        assertEquals(NOW, FeedDate.millis(NOW, NOW));
        assertEquals(1_400_000_000_000L, FeedDate.millis(1_400_000_000L, NOW));
        for (Object bad : new Object[] { null, "yesterday", 17L, 1_399_999_999L, -1L, Long.MAX_VALUE,
                Long.MIN_VALUE, NOW + 86_400_000L, NOW * 1000 }) {
            assertEquals(0, FeedDate.millis(bad, NOW));
        }
    }

    @Test public void distinguishesEmptySlotsFromDatesAndCounters() {
        for (String empty : new String[]{null, "", " ", "·", " •\u00a0", "\u200f·\u202f", "\u061c"}) {
            assertFalse(FeedDate.hasContent(empty));
        }
        for (String occupied : new String[]{"· 2d", "5 дней назад", " • 12K", "2026-03-15"}) {
            assertTrue(FeedDate.hasContent(occupied));
        }
    }

    @Test public void leavesAbsentAndUnexpectedLabelsUntouched() {
        for (String text : new String[]{null, "", " · ", " ·\u00a0", "creator", "name · 5d", "2026-03-15"}) {
            assertNull(FeedDate.prefix(text));
        }
    }

    @Test public void keepsLocalizedSeparatorAndSpacing() {
        assertEquals("· ", FeedDate.prefix("· 5 ч. назад"));
        assertEquals(" ·\u202f", FeedDate.prefix(" ·\u202f2d ago"));
        assertEquals("\u200f•\u00a0", FeedDate.prefix("\u200f•\u00a0أمس"));
        assertEquals("·", FeedDate.prefix("·昨日"));
    }

    @Test public void countryAndTimeAreIndependentAndIdempotent() {
        String ru = RegionFlag.of("RU"), de = RegionFlag.of("de");
        String nativeDate = " ·\u202f2d ago";
        String exact = "30 нояб., 21:31";
        assertEquals(nativeDate + " " + ru, FeedDate.label(nativeDate, null, ru));
        assertEquals(" ·\u202f" + exact, FeedDate.label(nativeDate, exact, null));
        String first = FeedDate.label(nativeDate, exact, ru);
        assertEquals(" ·\u202f" + exact + " " + ru, first);
        assertEquals(first, FeedDate.label(first, exact, ru));
        assertEquals(" ·\u202f" + exact + " " + de, FeedDate.label(first, null, de));
        assertEquals(" ·\u202f" + exact, FeedDate.label(first, null, null));
    }

    @Test public void invalidLabelsAndEmptyCountryDoNotInventMetadata() {
        assertNull(FeedDate.label(null, "May 10", RegionFlag.of("US")));
        assertEquals("name", FeedDate.label("name", "May 10", RegionFlag.of("US")));
        assertEquals("· 2d", FeedDate.label("· 2d", null, RegionFlag.of("")));
        assertEquals("· 2d", FeedDate.label("· 2d", null, RegionFlag.of("1?")));
    }

    @Test public void countsAndHighlightsNeverEnterTheCreationDateBranch() {
        Object post = new Object();
        FeedDate.Bind bind = new FeedDate.Bind(null, post);
        assertNull(bind.datedPost());
        bind.scheduled(new Object(), false);
        assertNull(bind.datedPost());
        bind.scheduled(post, null);
        assertNull(bind.datedPost());
        bind.scheduled(post, true);
        assertNull(bind.datedPost());
        bind.scheduled(post, false);
        assertSame(post, bind.datedPost());
    }

    @Test public void nestedAndDisabledRowsCannotReuseTheOuterTimestamp() {
        Object post = new Object();
        FeedDate.Bind outer = new FeedDate.Bind(null, post);
        outer.scheduled(post, false);
        FeedDate.Bind nested = new FeedDate.Bind(outer, null);
        nested.scheduled(null, false);
        nested.scheduled(post, false);
        assertNull(nested.datedPost());
        assertSame(post, nested.parent.datedPost());
    }
}
