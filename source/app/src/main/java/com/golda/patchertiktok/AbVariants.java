package com.golda.patchertiktok;

import com.golda.patchertiktok.I18n.S;

/** Display names for known TikTok variants. Unknown values always keep the full editor. */
final class AbVariants {
    static final class Choice {
        final String value;
        final S label;

        Choice(String value, S label) { this.value = value; this.label = label; }

        S state() {
            if (label == S.AB_LAB_ON) return S.AB_STATE_ON;
            if (label == S.AB_LAB_OFF) return S.AB_STATE_OFF;
            return label;
        }
    }

    private static final Choice[] NONE = {};
    private static final Choice[] BINARY = enabled("1");
    private static final Choice[] LOCK = enabled("120");
    private static final Choice[] COLLECTION = enabled("2");
    private static final Choice[] FAVORITE = enabled("3");
    private static final Choice[] DATE = { new Choice("v3", S.AB_LAB_ON) };
    private static final Choice[] SORT = { new Choice("2", S.AB_ALL_OPTIONS) };
    private static final Choice[] TRANSLATE = { new Choice("2", S.AB_TRANSLATE_ALL) };
    private static final Choice[] PHOTOS = { new Choice("2", S.AB_NINE_PHOTOS) };
    private static final Choice[] ANIMATION = { new Choice("2", S.AB_NEW_STYLE) };
    private static final Choice[] PROFILE = { new Choice("11", S.AB_NEW_STYLE) };
    private static final Choice[] CLASSIC = { new Choice("0", S.AB_CLASSIC) };

    private AbVariants() { }

    private static Choice[] enabled(String value) {
        return new Choice[]{new Choice(value, S.AB_LAB_ON), new Choice("0", S.AB_LAB_OFF)};
    }

    static Choice[] choices(AbFlagSearch.Hit hit) {
        if (hit.kind == 'S' && "feed_title_timestamp_trial".equals(hit.key)) return DATE;
        if (hit.kind != 'I' && hit.kind != 'J') return NONE;
        if (AbCatalogUi.switchState(hit) != null) return BINARY;
        switch (hit.key) {
            case "long_press_speed_up_lock": return LOCK;
            case "enable_favorite_long_click": return COLLECTION;
            case "add_comments_to_favorites": return FAVORITE;
            case "comment_sort_opt_style": return SORT;
            case "comment_auto_translation_consumer_style": return TRANSLATE;
            case "comment_multi_photo_group": return PHOTOS;
            case "tt_comment_hate_animation_opt": return ANIMATION;
            case "profile_left_align_ab_group": return PROFILE;
            case "tt_cmt_new_emoji": case "tt_im_new_emoji":
            case "tt_repost_new_emoji": case "im_story_use_new_emoji": return CLASSIC;
            default: return NONE;
        }
    }

    static S label(AbFlagSearch.Hit hit, String raw) {
        if (raw != null) {
            for (Choice choice : choices(hit)) if (choice.value.equals(raw)) return choice.state();
        }
        return null;
    }
}
