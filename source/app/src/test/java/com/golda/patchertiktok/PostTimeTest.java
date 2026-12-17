package com.golda.patchertiktok;

import java.time.Instant;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.BiFunction;
import org.junit.Test;
import static org.junit.Assert.*;

public class PostTimeTest {
    @Test public void brokenSkeletonProvidersCannotBreakTheDateOrLoseSeconds() {
        long post = Instant.parse("2025-12-31T23:59:07Z").toEpochMilli();
        TimeZone utc = TimeZone.getTimeZone("UTC");
        for (String pattern : new String[]{null, "", "  ", "dMMMyjms", "unknown!"}) {
            PostTime formatter = new PostTime();
            assertEquals("31 Dec 2025, 23:59:07", formatter.format(post, post + 60_000L,
                    Locale.US, utc, true, (locale, skeleton) -> pattern));
            assertEquals("31 Dec 2025, 23:59:07", formatter.format(post, post + 60_000L,
                    Locale.US, utc, true, (locale, skeleton) -> { throw new AssertionError("not cached"); }));
        }
        assertEquals("31 Dec, 23:59", new PostTime().format(post, post, Locale.US, utc, false,
                (locale, skeleton) -> { throw new IllegalArgumentException("bad skeleton"); }));
    }

    @Test public void datePatternsAreReusedButRespectYearSecondsLocaleAndZone() {
        PostTime formatter = new PostTime();
        long post = Instant.parse("2025-12-31T23:59:07Z").toEpochMilli();
        long now = post + 60_000L;
        java.util.List<String> made = new java.util.ArrayList<>();
        BiFunction<Locale, String, String> patterns = (locale, skeleton) -> {
            made.add(locale.getLanguage() + " " + skeleton);
            return "dd MMM " + (skeleton.contains("y") ? "yyyy " : "") + "HH:mm" + (skeleton.endsWith("s") ? ":ss" : "");
        };
        TimeZone utc = TimeZone.getTimeZone("UTC");
        assertEquals("31 Dec 2025 23:59", formatter.format(post, now, Locale.US, utc, false, patterns));
        assertEquals("31 Dec 2025 23:59", formatter.format(post, now, Locale.US, utc, false, patterns));
        assertEquals("31 Dec 2025 23:59:07", formatter.format(post, now, Locale.US, utc, true, patterns));
        assertEquals("31 Dec 23:59", formatter.format(post, post, Locale.US, utc, false, patterns));
        assertEquals(3, made.size());
        TimeZone east = TimeZone.getTimeZone("GMT+02:00");
        assertEquals("01 Jan 01:59", formatter.format(post, now, Locale.US, east, false, patterns));
        assertTrue(formatter.format(post, now, Locale.forLanguageTag("ru-RU"), east, true, patterns).contains("янв"));
        assertEquals(java.util.Arrays.asList("en dMMMyjm", "en dMMMyjms", "en dMMMjm", "en dMMMjm", "ru dMMMjms"), made);
    }
}
