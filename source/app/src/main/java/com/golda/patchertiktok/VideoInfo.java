package com.golda.patchertiktok;

import com.golda.patchertiktok.I18n.S;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local metadata for one explicit tap. Never build a history or retrieve a second copy of the post. */
final class VideoInfo {
    private VideoInfo() { }

    static final class Fact {
        final S name;
        final String value;
        final String copy;
        final String flag;

        Fact(S name, String value) { this(name, value, value, null); }

        Fact(S name, String value, String copy, String flag) {
            this.name = name;
            this.value = value;
            this.copy = copy;
            this.flag = flag;
        }
    }

    static List<Fact> read(Object post, Locale locale, long now) {
        List<Fact> facts = new ArrayList<>(10);
        if (post == null) return facts;
        long time = FeedDate.millis(Reflect.call(post, "getCreateTime"), now);
        if (time != 0) {
            DateFormat date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, locale);
            facts.add(new Fact(S.VIDEO_PUBLISHED, date.format(new java.util.Date(time))));
        }
        Object video = Reflect.call(post, "getVideo");
        // A photo carousel can expose the generated slideshow's dimensions and sound length.
        if (video != null && DownloadModels.photoImages(post).isEmpty()) {
            String length = duration(number(video, "getDuration"));
            if (length != null) facts.add(new Fact(S.VIDEO_DURATION, length));
            long w = number(video, "getWidth"), h = number(video, "getHeight");
            if (w > 0 && w <= 65535 && h > 0 && h <= 65535)
                facts.add(new Fact(S.VIDEO_RESOLUTION, w + " × " + h));
        }
        country(facts, S.RI_VIDEO_REGION, PostRegion.video(post), locale);
        country(facts, S.RI_REGION, PostRegion.creator(PostRegion.author(post)), locale);
        Object stats = Reflect.call(post, "getStatistics");
        Object id = Reflect.call(post, "getAid"), owner = Reflect.call(stats, "getAid");
        if (stats != null && (!(id instanceof String) || !(owner instanceof String)
                || ((String) owner).isEmpty() || id.equals(owner))) {
            NumberFormat format = NumberFormat.getIntegerInstance(locale);
            count(facts, S.VIDEO_VIEWS, stats, "getPlayCount", format);
            count(facts, S.VIDEO_LIKES, stats, "getDiggCount", format);
            count(facts, S.VIDEO_COMMENTS, stats, "getCommentCount", format);
            count(facts, S.VIDEO_SHARES, stats, "getShareCount", format);
            count(facts, S.VIDEO_SAVES, stats, "getCollectCount", format);
        }
        return facts;
    }

    private static void country(List<Fact> facts, S label, String code, Locale locale) {
        if (code == null) return;
        String iso = code.toUpperCase(Locale.ROOT);
        String name = new Locale("", iso).getDisplayCountry(locale);
        if (name.isEmpty()) name = iso;
        facts.add(new Fact(label, name, name.equals(iso) ? iso : name + " (" + iso + ")", RegionFlag.of(iso)));
    }

    private static void count(List<Fact> facts, S name, Object stats, String method, NumberFormat format) {
        long value = number(stats, method);
        // TikTok's primitive long also returns 0 for counters omitted from the response.
        if (value > 0) facts.add(new Fact(name, format.format(value), Long.toString(value), null));
    }

    private static long number(Object target, String method) {
        Object value = Reflect.call(target, method);
        return value instanceof Integer || value instanceof Long ? ((Number) value).longValue() : -1;
    }

    static String duration(long ms) {
        if (ms <= 0 || ms > Integer.MAX_VALUE) return null;
        long seconds = Math.max(1, ms / 1000);
        return seconds < 3600 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
