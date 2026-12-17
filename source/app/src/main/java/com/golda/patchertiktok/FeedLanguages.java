package com.golda.patchertiktok;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Languages of the original post, independent of any SIM, uploader or viewer country. */
final class FeedLanguages {
    enum Match { ALLOWED, OTHER, UNKNOWN }

    private static volatile FeedLanguages cached;
    final Set<String> codes;
    final String csv;
    private final String raw;
    private final String appLanguage;

    private FeedLanguages(String raw, String appLanguage) {
        this.raw = raw;
        this.appLanguage = appLanguage;
        Set<String> chosen = CommentTranslatePolicy.exclusions(raw);
        String fallback = language(appLanguage);
        codes = !chosen.isEmpty() || fallback.isEmpty() ? chosen : Collections.singleton(fallback);
        csv = String.join(",", codes);
    }

    /** Parse once per selection, not per post. Empty means follow the app, including after a locale change. */
    static FeedLanguages forSelection(String raw, String appLanguage) {
        if (raw == null) raw = "";
        if (appLanguage == null) appLanguage = "";
        FeedLanguages value = cached;
        if (value == null || !value.raw.equals(raw) || !value.appLanguage.equals(appLanguage)) {
            value = new FeedLanguages(raw, appLanguage);
            cached = value;
        }
        return value;
    }

    static FeedLanguages active() {
        if (!Prefs.on(Prefs.FILTER_LANGUAGE)) return null;
        FeedLanguages choice = forSelection(Prefs.text(Prefs.FEED_LANGUAGES), I18n.locale().getLanguage());
        return choice.codes.isEmpty() ? null : choice;
    }

    /** The host may edit a returned list. Never share the preference or a cached mutable list. */
    List<String> requestList() { return new ArrayList<>(codes); }

    /** Backups and the picker use comma-separated language tags. Reject a broken list as a whole. */
    static String normalize(String text) {
        if (text == null || text.length() > 4096) return null;
        if (text.trim().isEmpty()) return "";
        Set<String> codes = new LinkedHashSet<>();
        for (String token : text.split(",", -1)) {
            String code = language(token);
            if (code.isEmpty()) return null;
            codes.add(code);
        }
        return String.join(",", codes);
    }

    private static String language(Object value) {
        if (!(value instanceof String)) return "";
        String text = (String) value;
        if (text.length() > 63 || "und".equalsIgnoreCase(text) || "zxx".equalsIgnoreCase(text)
                || "mul".equalsIgnoreCase(text)) return "";
        return CommentTranslatePolicy.language(text);
    }

    private static Object read(Object object, String getter, String field) {
        if (object == null) return null;
        Object result = Reflect.call(object, getter);
        return result != null ? result : Reflect.get(object, field);
    }

    private Match classify(Object value) {
        String code = language(value);
        return code.isEmpty() ? Match.UNKNOWN : codes.contains(code) ? Match.ALLOWED : Match.OTHER;
    }

    private Match originalCaptions(Object post) {
        // getVideo() can point at a translated copy on newer builds.
        Object video = read(post, "getOriginalVideo", "_video");
        if (video == null && !Boolean.TRUE.equals(read(post, "getIsPlayingTranslatedVideo", "isPlayingTranslatedVideo"))) {
            video = read(post, "getVideo", "video");
        }
        Object model = read(video, "getCaptionModel", "captionModel");
        if (model == null) return Match.UNKNOWN;
        Object original = read(model, "getOriginalCaptionLanguage", "originalCaptionLanguage");
        Match result = classify(original instanceof String ? original : read(original, "getLanguageCode", "languageCode"));
        if (result == Match.ALLOWED) return result;
        Object tracks = read(model, "getCaptionList", "captionList");
        if (!(tracks instanceof List<?>)) return result;
        // A translated track in the viewer's language says nothing about the original.
        int remaining = 32;
        for (Object track : (List<?>) tracks) {
            if (--remaining < 0) break;
            if (!Boolean.TRUE.equals(read(track, "isOriginalCaption", "isOriginalCaption"))
                    || Boolean.TRUE.equals(read(track, "isRealtimeTranslated", "isRealtimeTranslated"))) continue;
            Match match = classify(read(track, "getLanguageCode", "languageCode"));
            if (match == Match.ALLOWED) return match;
            if (match == Match.OTHER) result = match;
        }
        return result;
    }

    Match match(Object post) {
        if (post == null || codes.isEmpty()) return Match.UNKNOWN;
        Match captions = originalCaptions(post);
        if (captions == Match.ALLOWED) return captions;
        Match sticker = classify(read(post, "getTextStickerMajorityLang", "textStickerMajorityLang"));
        if (sticker == Match.ALLOWED) return sticker;
        Match title = classify(read(post, "getPhotoTitleLanguageCode", "photoTitleLanguageCode"));
        if (title == Match.ALLOWED) return title;
        if (captions == Match.OTHER || sticker == Match.OTHER || title == Match.OTHER) return Match.OTHER;
        // A marketing caption, translated description, music or hashtags must not outweigh the video.
        Match description = classify(read(post, "getDescLanguage", "descLanguage"));
        if (description == Match.UNKNOWN) return description;
        Object text = read(post, "getDesc", "desc");
        if (!(text instanceof String) || !hasWords((String) text)) return Match.UNKNOWN;
        return description;
    }

    /** Skip usernames, hashtags and URLs. Keep the scan bounded even for a very long caption. */
    static boolean hasWords(String text) {
        int end = Math.min(512, text.length());
        boolean skip = false;
        int letters = 0;
        for (int i = 0; i < end; i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                skip = false;
            } else if (c == '#' || c == '@' || c == '＃' || c == '＠') {
                skip = true;
            } else if (!skip) {
                if (text.regionMatches(true, i, "http://", 0, 7)
                        || text.regionMatches(true, i, "https://", 0, 8)
                        || text.regionMatches(true, i, "www.", 0, 4)) skip = true;
                else if (Character.isLetter(c) && ++letters >= 2) return true;
            }
        }
        return false;
    }
}
