package com.golda.patchertiktok;

import com.golda.patchertiktok.I18n.S;

/** Visible labels can be compact. Search, backups and accessibility keep the full wording. */
final class SettingStyle {
    private SettingStyle() { }

    static S title(S key) {
        switch (key) {
            case ADS: return S.ADS_SHORT;
            case LIVE: return S.LIVE_SHORT;
            case HIDE_PHOTOS: return S.PHOTOS_SHORT;
            case ACQUAINTANCES: return S.CONTACTS_SHORT;
            case PROMO: return S.PROMO_SHORT;
            case AI_CONTENT: return S.AI_SHORT;
            case HIDE_SEEN: return S.SEEN_SHORT;
            case REGION: return S.SIM_REGION;
            case REGION_LANGUAGE: return S.LANGUAGE_SHORT;
            case FEED_REGION_OWN: return S.OWN_SHORT;
            case FEED_REGION: return S.FEED_COUNTRY_SHORT;
            default: return key;
        }
    }

    static S hint(S key, S full) {
        switch (key) {
            case ADS: return S.ADS_HINT;
            case LIVE: return S.LIVE_HINT;
            case HIDE_PHOTOS: case HIDE_SEEN: return S.RECS_ONLY;
            case ACQUAINTANCES: return S.CONTACTS_HINT;
            case PROMO: return S.PROMO_HINT;
            case AI_CONTENT: return S.AI_HINT;
            case OLD_VIDEOS: return S.OLD_HINT;
            case CUSTOM_FILTER: return S.RULES_HINT;
            case REGION_LANGUAGE: return S.LANGUAGE_HINT;
            case FILTER_LANGUAGE: return S.FILTER_LANGUAGE_HINT;
            case FEED_REGION_OWN: return S.OWN_HINT;
            case AUTO_SCROLL: return S.AUTO_HINT;
            case REMEMBER_SPEED: return S.SPEED_HINT;
            case EXTRA_GESTURES: return S.GESTURES_HINT;
            case SPEED_3X: case COMMENT_REPOSTS: return null;
            // Actions that need a warning should remain explicit even with details collapsed.
            case NEW_PROFILE: case AB_LAB: case BLOCK_HOLD_REPOST: case SELF_REPOST: case LIST_BAR: case RECAP:
            case GHOST_READ: case READ_ON_REPLY: case AUTO_STREAK: case SPOOF_ANDROID_ID:
            case LIVE_RECORD: case NO_TRACKERS: case NO_TIKTOK_ANALYTICS:
            case AUTO_TRANSLATE: case REGION_DETAILS: case COMMENT_MEDIA: case COPY_PROFILE:
            case COMMENT_ACTIONS: case MESSAGE_LINKS: case COPY_COMMENT: case BIO_LINKS: case VIDEO_INFO:
            case BURN_IN: case PREFER_H264: case UPLOAD_ORIGINAL: return full;
            default: return full == null || I18n.get(full).length() > 58 ? null : full;
        }
    }

    static Glyph.Kind fallback(S key) {
        switch (key) {
            case REGION: case FEED_REGION_OWN: case REGION_LANGUAGE: case FILTER_LANGUAGE:
            case FEED_LANGUAGES: case REGION_DETAILS: case AUTHOR_REGION: return Glyph.Kind.GLOBE;
            case ACQUAINTANCES: case CONTACTS_SHORT: case COPY_PROFILE: case NEW_PROFILE:
            case HIDE_FRIENDS_TAB: return Glyph.Kind.ACCOUNT;
            case AB_LAB: case AB_LAB_OPEN: case AB_LAB_TITLE: return Glyph.Kind.FLASK;
            case LIVE: case REMEMBER_SPEED: case AUTO_SCROLL: case RESUME_POSITION:
            case SPEED_3X: case DOUBLE_TAP_ACTION: case EXTRA_GESTURES: return Glyph.Kind.PLAY;
            case HIDE_PHOTOS: case PHOTO_BEST: case COMMENT_PHOTOS: case SAVE_ALL_PHOTOS:
                return Glyph.Kind.IMAGE;
            case COMMENT_REPOSTS: case EXTRA_COMMENT_TOOLS: case COPY_COMMENT: return Glyph.Kind.COMMENT;
            case DOWNLOAD_ANY: case NO_WATERMARK: case AVATAR_DOWNLOAD: return Glyph.Kind.DOWNLOAD;
            case ACCENT: case ACCENT_PICK: return Glyph.Kind.PALETTE;
            case CUSTOM_FILTER: case FILTER_SETUP: return Glyph.Kind.TUNE;
            case LIST_BAR: return Glyph.Kind.SORT;
            case RECAP: return Glyph.Kind.PLAY;
            case RECAP_OPEN: return Glyph.Kind.CALENDAR;
            case SAVED_VIDEOS: return Glyph.Kind.BOOKMARK_FILLED;
            case VIDEO_INFO: return Glyph.Kind.INFO_FILLED;
            case COMMENT_ACTIONS: return Glyph.Kind.TEXT;
            case MESSAGE_LINKS: return Glyph.Kind.COMMENT;
            default: return Glyph.Kind.FEED;
        }
    }

    /** Names are resolved against the installed host. No resource IDs or assets are bundled. */
    static String icon(S key) {
        switch (key) {
            case ADS: return "horn_fill";
            case LIVE:
            case LIVE_RECORD: return "live_tv_fill";
            case HIDE_PHOTOS:
            case PHOTO_BEST: return "image_square_mountain_fill";
            case ACQUAINTANCES:
            case HIDE_FRIENDS_TAB: return "two_person_fill";
            case PROMO: return "bag_fill";
            case AI_CONTENT: return "ai_sparkles_fill";
            case OLD_VIDEOS:
            case EXTRA_FEED_DATE:
            case ACCOUNT_DATE: return "calendar_fill";
            case OLD_AGE:
            case EXACT_TIME:
            case MESSAGE_TIME: return "clock_fill";
            case HIDE_SEEN: return "watch_history_fill";
            case CUSTOM_FILTER: return "filter_fill";
            case FILTER_SETUP:
            case QUALITY_PICKER:
            case NO_TIKTOK_ANALYTICS:
            case AB_LAB_OPEN: return "control_fill";
            case REGION:
            case REGION_DETAILS:
            case EXTERNAL_BROWSER: return "globe_fill";
            case FEED_REGION:
            case EXTRA_AUTO_SCROLL: return "feed_content_fill";
            case REGION_LANGUAGE: case FILTER_LANGUAGE: case FEED_LANGUAGES:
            case AUTO_TRANSLATE: return "languages_fill";
            case HIDE_PARTS:
            case GHOST_POSTS: return "eye_slash_fill";
            case FEED_REGION_OWN:
            case AUTHOR_REGION: return "flag_fill";
            case DOUBLE_TAP_ACTION: return "hand_double_click_fill";
            case AUTO_SCROLL: return "auto_scroll_fill";
            case HOLD_SPEED:
            case REMEMBER_SPEED:
            case HD_BITRATE: return "speed_meter_fill";
            case SPEEDS: return "list_play_fill";
            case SPEED_3X: return "play_next_fill";
            case EXTRA_GESTURES: return "hand_long_press_fill";
            case RESUME_POSITION: return "play_circle_fill";
            case UNMUTE: return "speaker_2_fill_ltr";
            case EXTRA_BACKGROUND_PLAY: return "headphone_fill";
            case REMEMBER_CLEAN: return "feed_content_clear_fill";
            case SEEKBAR: return "play_rectangle_fill";
            case EXACT_TIME_SECONDS: return "timer_moving_fill";
            case EXACT_COUNTS: return "eye_fill";
            case VIDEO_INFO: return "info_circle_fill";
            case PIP_FEED: return "picture_in_picture_fill";
            case PREFER_H264: return "video_fill";
            case QUALITY_WIFI: return "wifi";
            case QUALITY_MOBILE: return "cellular_data_fill";
            case NO_HDR:
            case KEEP_BRIGHTNESS: return "sun_fill";
            case HIDE_VPN: return "shield_fill";
            case ACCENT: return "colors_fill";
            case ACCENT_PICK: return "pencil_fill";
            case AMOLED:
            case BURN_IN_DIM: return "moon_fill";
            case FONT: return "a_rectangle_fill";
            case CLASSIC_EMOJI: return "emoji_fill";
            case BURN_IN:
            case SPOOF_ANDROID_ID: return "phone_fill";
            case REFRESH_RATE: return "arrow_clockwise_fill";
            case DIM_TOP_BAR: return "arrow_to_top_fill";
            case DIM_BOTTOM_BAR: return "arrow_to_down_fill";
            case HIDE_CREATE_TAB: return "plus_in_rec_fill";
            case NEW_PROFILE:
            case COPY_PROFILE:
            case AVATAR_DOWNLOAD:
            case GHOST_PROFILE: return "person_fill";
            case HIDE_INBOX_STORIES:
            case STORY_DOWNLOAD:
            case GHOST_STORIES: return "story_highlight_fill";
            case HIDE_INBOX_SUGGESTED: return "person_plus_fill";
            case READ_ALL:
            case GHOST_READ: return "message_fill";
            case KEEP_UNSENT: return "archive_box_fill";
            case EXTRA_CHAT_ARCHIVE: return "archive_fill";
            case COPY_COMMENT: return "doc_on_doc_fill";
            case TRANSLATE_EXCLUDE: return "languages_tick_fill";
            case SAVED_VIDEOS:
            case EXTRA_FAVORITES: return "bookmark_fill";
            case EXTRA_COMMENT_MEDIA: return "microphone_fill";
            case EXTRA_COMMENT_TOOLS:
            case COMMENT_MEDIA:
            case COMMENT_REPOSTS: return "comment_fill";
            case COMMENT_PHOTOS:
            case SAVE_ALL_PHOTOS: return "image_stack_fill";
            case COMMENT_HANDLE: return "person_tag_fill";
            case COMMENT_NO_LIMIT: return "bubble_line_fill";
            case NO_WATERMARK: return "video_play_fill";
            case DOWNLOAD_ANY: return "download_fill";
            case DL_PLACE: return "folder_open_fill";
            case OFFLINE_MORE: return "cloud_arrow_down_fill";
            case CHAT_STICKER: return "sticker_fill";
            case HD_UPLOAD: return "arrow_up_circle_fill";
            case UPLOAD_ORIGINAL: return "video_transfer_fill";
            case BIO_LINKS:
            case CLEAN_LINKS: return "link_fill";
            case COMMENT_ACTIONS: return "select_text";
            case MESSAGE_LINKS: return "message_fill";
            case SCREENSHOTS: return "screenshot_fill";
            case GHOST_HIGHLIGHTS: return "star_circle_fill";
            case GHOST_TYPING: return "keyboard_circle_fill";
            case GHOST_ONLINE: return "person_dot_fill";
            case READ_ON_REPLY: return "paperplane_fill";
            case BLOCK_LOCATION: return "map_pin_fill";
            case HIDE_ROOT: return "lock_fill";
            case NO_MOTION_SENSORS: return "phone_shake_fill";
            case HIDE_PASSKEY: return "person_passkey_fill";
            case NO_TRACKERS: return "shield_lock_fill";
            case AUTO_STREAK: return "fire_fill";
            case LIST_BAR: return "arrow_up_arrow_down_fill";
            case RECAP: return "line_chart_fill";
            case RECAP_OPEN: return "trophy_fill";
            case LIKED_VIDEOS:
            case BLOCK_HOLD_REPOST: return "heart_fill";
            case REPOSTED_VIDEOS:
            case SELF_REPOST: return "repost_fill";
            case REPOST_PURGE: return "trash_bin_fill";
            case NO_LOGIN_WALL: return "person_key_fill";
            case NO_HASHTAG_LIMIT: return "fire_hashtag_fill";
            case CAMERA_EXTRAS: return "camera_fill";
            case AB_LAB:
            case AB_LAB_TITLE: return "beaker_fill";
            default: return null;
        }
    }
}
