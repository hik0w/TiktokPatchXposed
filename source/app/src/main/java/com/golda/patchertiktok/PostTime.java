package com.golda.patchertiktok;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.BiFunction;

/** One instance per formatting thread, with four patterns for seconds and earlier years. */
final class PostTime {
    private final SimpleDateFormat[] formats = new SimpleDateFormat[4];
    private final Date value = new Date();
    private Calendar calendar;
    private Locale locale;
    private TimeZone zone;

    String format(long millis, long now, Locale language, TimeZone currentZone, boolean seconds,
            BiFunction<Locale, String, String> pattern) {
        if (!language.equals(locale) || !currentZone.equals(zone)) {
            locale = language;
            zone = currentZone;
            calendar = Calendar.getInstance(zone, locale);
            java.util.Arrays.fill(formats, null);
        }
        calendar.setTimeInMillis(now);
        int year = calendar.get(Calendar.YEAR);
        calendar.setTimeInMillis(millis);
        boolean thisYear = calendar.get(Calendar.YEAR) == year;
        int slot = (thisYear ? 0 : 1) + (seconds ? 2 : 0);
        SimpleDateFormat format = formats[slot];
        if (format == null) {
            String skeleton = (thisYear ? "dMMM" : "dMMMy") + (seconds ? "jms" : "jm");
            // Some providers return the ICU skeleton unchanged. Its 'j' is not a
            // SimpleDateFormat field. Keep a usable time even if pattern resolution fails.
            try {
                String resolved = pattern.apply(locale, skeleton);
                if (resolved != null && !resolved.trim().isEmpty() && !resolved.equals(skeleton)) {
                    format = new SimpleDateFormat(resolved, locale);
                }
            } catch (IllegalArgumentException unsupportedPattern) {
                // Use the portable pattern below.
            }
            if (format == null) {
                String day = thisYear ? "d MMM" : "d MMM yyyy";
                format = new SimpleDateFormat(day + (seconds ? ", HH:mm:ss" : ", HH:mm"), locale);
            }
            format.setTimeZone(zone);
            formats[slot] = format;
        }
        value.setTime(millis);
        return format.format(value);
    }
}
