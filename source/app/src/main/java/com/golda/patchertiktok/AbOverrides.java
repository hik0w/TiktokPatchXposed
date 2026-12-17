package com.golda.patchertiktok;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;


/**
 * Overrides TikTok's server-side A/B experiments and settings. This is what unlocks comment
 * reposts, the new profile layout with banners and other features TikTok rolls out gradually.
 * Values are fixed when TikTok starts; changing a toggle needs a restart.
 */
final class AbOverrides {
    private static final String SETTINGS_MANAGER = "com.bytedance.ies.abmock.SettingsManager";
    private static final String LIVE_SETTINGS = "com.bytedance.android.live_settings.SettingsManager";
    /** A string only ABManager's getters use; it locates the obfuscated class in any build. */
    private static final String AB_MANAGER_FINGERPRINT = "player_setting_enable_ab_cache";

    private static final Map<String, Object> VALUES = new HashMap<>();

    private AbOverrides() { }

    static Map<String, Object> values() { return VALUES; }

    /** Keys currently forced by our module switches, formatted as "T:value" for the A/B lab UI. */
    static Map<String, String> forced() {
        Map<String, String> out = new java.util.TreeMap<>();
        for (Map.Entry<String, Object> entry : VALUES.entrySet()) {
            out.put(entry.getKey(), AbLab.typed(entry.getValue()));
        }
        return out;
    }

    static void install(ClassLoader loader) {
        VALUES.clear();
        collect();
        boolean lab = Prefs.on(Prefs.AB_LAB);
        if (VALUES.isEmpty() && !lab) return;
        int hooks = 0;
        Class<?> settings = Hooks.findClass(SETTINGS_MANAGER, loader);
        if (settings != null) hooks += hookGetters(settings, "", lab);
        Class<?> ab = Discovery.firstClass(loader, AB_MANAGER_FINGERPRINT);
        if (ab != null) hooks += hookGetters(ab, "", lab);
        int liveHooks = 0;
        if (lab) {
            Class<?> live = Hooks.findClass(LIVE_SETTINGS, loader);
            if (live != null) liveHooks = hookGetters(live, AbLab.LIVE_PREFIX, true);
        }
        RuntimeLog.log("A/B overrides: " + VALUES.size() + " mod keys, " + AbLab.overrideCount()
                + " lab keys, " + hooks + " getters"
                + (liveHooks > 0 ? " (+" + liveHooks + " live)" : "")
                + (ab == null ? " (ABManager not found)" : " in " + ab.getName()));
    }

    private static void collect() {
        if (Prefs.on(Prefs.ADS)) {
            // Only keys TikTok 47.1.4 still reads through these managers; feed and rendered ads are
            // removed from the models elsewhere.
            for (String key : new String[]{"enable_normal_splash_ad", "enable_normal_splash_ad_ab", "splash_ad_enable",
                    "aweme_splash_first_launch_enabled", "enable_splash_show_count_for_empty"}) {
                VALUES.put(key, false);
            }
        }
        if (Prefs.on(Prefs.COMMENT_REPOSTS)) {
            VALUES.put("tt_comment_repost_interaction", 1);
            VALUES.put("repost_support_reply", 1);
            VALUES.put("repost_support_digg", 1);
        }
        // Only the own-author gate of Repost; TikTok's other repost permissions still apply.
        if (Prefs.on(Prefs.SELF_REPOST)) VALUES.put("enable_self_repost", 1);
        if (Prefs.on(Prefs.NEW_PROFILE)) {
            VALUES.put("profile_bg_in_allow_list", 1);
            VALUES.put("profile_bg_enable_consumption_group", 3);
            VALUES.put("tux_profile_icon_update", 1);
            VALUES.put("profile_left_align", 1);
            VALUES.put("profile_left_align_ab_group", 11);
            VALUES.put("profile_left_align_avatar_and_info_merge", 1);
            VALUES.put("profile_left_align_small_avatar", 0);
            VALUES.put("profile_left_align_pronouns", 1);
            VALUES.put("profile_left_align_recommend_card", 1);
            for (String key : new String[]{"profile_left_align_avatar_opt", "profile_left_align_avatar_at_right_opt",
                    "profile_left_align_right_avatar_nickname_opt_v2", "enable_profile_left_align_second_line_two_lines_show",
                    "profile_left_align_relation_info_font_size_opt", "profile_left_align_right_avatar_large_font_opt",
                    "profile_left_align_bio_style_opt", "profile_left_align_cta_style_opt",
                    "profile_left_align_advance_feature_style_opt",
                    "profile_left_align_right_avatar_nickname_wordbreak_opt"}) {
                VALUES.put(key, true);
            }
        }
        // Group 2 is the one whose keyboard takes up to nine pictures.
        if (Prefs.on(Prefs.COMMENT_PHOTOS)) VALUES.put("comment_multi_photo_group", 2);
        // The publish screen's hashtag guard is off, and its cap high if another check reads it.
        if (Prefs.on(Prefs.NO_HASHTAG_LIMIT)) {
            VALUES.put("studio_publish_limit_hashtag_switch", false);
            VALUES.put("studio_publish_hashtag_max_limit", 999);
        }
        if (Prefs.on(Prefs.SPEED_3X)) VALUES.put("feed_support_3x_speed", true);
        // TikTok rolls its own emoji set out per place; off, each place goes back to the classic ones.
        if (Prefs.on(Prefs.CLASSIC_EMOJI)) {
            for (String key : new String[]{"tt_cmt_new_emoji", "tt_im_new_emoji", "tt_repost_new_emoji", "im_story_use_new_emoji"}) {
                VALUES.put(key, 0);
            }
        }
        // Without this experiment TikTok draws the older comment cells, which have no translate
        // button at all. With it, each foreign comment gets TikTok's own one; style 2 adds the
        // "translate all" button left of the panel's close X. Nothing translates until tapped.
        VALUES.put("comment_auto_translation_enabled", true);
        VALUES.put("comment_auto_translation_consumer_style", 2);
        VALUES.put("comment_auto_translation_not_translate_by_default", true);
        // TikTok's floating video window (needs "display over other apps"); phones and tablets.
        if (Prefs.on(Prefs.PIP_FEED)) {
            VALUES.put("enable_pip_feed", 1);
            VALUES.put("enable_pip_feed_pad", 1);
        }
        // An unedited video goes up as the file itself (TikTok's own "upload directly"), and the
        // gallery lets 4K videos in instead of refusing them.
        if (Prefs.on(Prefs.UPLOAD_ORIGINAL)) {
            VALUES.put("enable_4k_import_benchmark", true);
            VALUES.put("studio_enable_ve_copy_with_metadata", true);
            VALUES.put("studio_enable_upload_source_file_directly", true);
        }
        if (Prefs.on(Prefs.CAMERA_EXTRAS)) {
            VALUES.put("camera_teleprompter_mode", 1);
            VALUES.put("video_capture_green_screen_standalone", true);
        }
        if (Prefs.on(Prefs.EXTRA_GESTURES)) {
            VALUES.put("long_press_speed_up_enable", true);
            VALUES.put("long_press_speed_up_lock", 120);
            VALUES.put("long_press_quick_comment", 1);
            VALUES.put("feed_long_press_panel_support_all_type", true);
        }
        if (Prefs.on(Prefs.EXTRA_FAVORITES)) {
            VALUES.put("add_comments_to_favorites", 3);
            VALUES.put("enable_favorite_long_click", 2);
        }
        if (Prefs.on(Prefs.EXTRA_COMMENT_MEDIA)) {
            VALUES.put("audio_comment_publish", 1);
            VALUES.put("comment_enable_live_photo", 1);
            VALUES.put("comment_by_shooting", 1);
        }
        if (Prefs.on(Prefs.EXTRA_COMMENT_TOOLS)) {
            // The sort menu's full set of choices is gated on exactly 2.
            VALUES.put("comment_sort_opt_style", 2);
            VALUES.put("comment_hate_opt", 1);
            VALUES.put("tt_comment_hate_animation_opt", 2);
        }
        if (Prefs.on(Prefs.EXTRA_CHAT_ARCHIVE)) VALUES.put("inbox_bb_archive_enable", 1);
        if (Prefs.on(Prefs.EXTRA_BACKGROUND_PLAY)) VALUES.put("background_play_enable", 1);
        if (Prefs.on(Prefs.EXTRA_AUTO_SCROLL)) VALUES.put("fyp_auto_scroll", 1);
        if (Prefs.on(Prefs.EXTRA_FEED_DATE)) VALUES.put("feed_title_timestamp_trial", "v3");
    }

    private static int hookGetters(Class<?> type, String prefix, boolean lab) {
        int count = 0;
        for (Method method : Reflect.methods(type)) {
            Class<?> result = method.getReturnType();
            if (result == void.class || Modifier.isAbstract(method.getModifiers())) continue;
            int keyIndex = -1;
            int classIndex = -1;
            Class<?>[] parameters = method.getParameterTypes();
            for (int index = 0; index < parameters.length; index++) {
                if (parameters[index] == String.class && keyIndex < 0) keyIndex = index;
                else if (parameters[index] == Class.class && classIndex < 0) classIndex = index;
            }
            if (keyIndex < 0) continue;
            int key = keyIndex;
            int clsIdx = classIndex;
            char kind = typeChar(result);
            boolean objectGetter = kind == 'O';
            if (objectGetter && !lab) continue;
            try {
                Hooks.hook(method, new Hooks.Hook() {
                    @Override protected void after(Hooks.Call param) {
                        if (param.hasThrowable()) return;
                        Object rawName = param.args[key];
                        if (!(rawName instanceof String)) return;
                        String name = (String) rawName;
                        String fullKey = prefix.isEmpty() ? name : prefix + name;
                        Object current = param.getResult();
                        if (lab) {
                            if (objectGetter) {
                                if (current != null) AbLab.observeObject(fullKey, current);
                            } else {
                                AbLab.observe(fullKey, kind, current == null ? "null" : String.valueOf(current));
                            }
                        }
                        // User lab override takes precedence over module defaults and server values.
                        if (lab) {
                            if (objectGetter) {
                                String json = AbLab.overrideValue(fullKey, 'O');
                                if (json != null) {
                                    Class<?> target = clsIdx >= 0 && param.args[clsIdx] instanceof Class<?>
                                            ? (Class<?>) param.args[clsIdx]
                                            : (current != null ? current.getClass() : result);
                                    Object parsed = AbLab.parseObject(fullKey, json, target);
                                    if (parsed != null) {
                                        param.setResult(parsed);
                                        return;
                                    }
                                }
                            } else {
                                String userVal = AbLab.overrideValue(fullKey, kind);
                                if (userVal != null) {
                                    Object converted = convert(userVal, result, current);
                                    if (converted != null) {
                                        param.setResult(converted);
                                        return;
                                    }
                                }
                            }
                        }
                        if (!prefix.isEmpty() || objectGetter) return;
                        Object value = VALUES.get(name);
                        if (value == null) return;
                        Object converted = convert(value, result, current);
                        if (converted != null) param.setResult(converted);
                    }
                });
                count++;
            } catch (Throwable ignored) { }
        }
        return count;
    }

    private static char typeChar(Class<?> type) {
        if (type == boolean.class || type == Boolean.class) return 'Z';
        if (type == int.class || type == Integer.class) return 'I';
        if (type == long.class || type == Long.class) return 'J';
        if (type == float.class || type == Float.class) return 'F';
        if (type == double.class || type == Double.class) return 'D';
        if (type == String.class) return 'S';
        return 'O';
    }

    /** Converts an override to the getter's return type; unknown object types are left alone. */
    static Object convert(Object value, Class<?> type, Object current) {
        Class<?> target = type;
        if (type == Object.class) {
            if (current == null) return null;
            target = current.getClass();
        }
        try {
            if (target == boolean.class || target == Boolean.class) {
                if (value instanceof Boolean) return value;
                if (value instanceof Number) return ((Number) value).intValue() != 0;
                String s = value.toString().trim();
                return "true".equalsIgnoreCase(s) || "1".equals(s);
            }
            if (target == int.class || target == Integer.class) {
                if (value instanceof Number) return ((Number) value).intValue();
                if (value instanceof Boolean) return (Boolean) value ? 1 : 0;
                String s = value.toString().trim();
                if ("true".equalsIgnoreCase(s)) return 1;
                if ("false".equalsIgnoreCase(s)) return 0;
                return Integer.parseInt(s);
            }
            if (target == long.class || target == Long.class) {
                if (value instanceof Number) return ((Number) value).longValue();
                if (value instanceof Boolean) return (Boolean) value ? 1L : 0L;
                String s = value.toString().trim();
                if ("true".equalsIgnoreCase(s)) return 1L;
                if ("false".equalsIgnoreCase(s)) return 0L;
                return Long.parseLong(s);
            }
            if (target == float.class || target == Float.class) {
                return value instanceof Number ? ((Number) value).floatValue() : Float.parseFloat(value.toString());
            }
            if (target == double.class || target == Double.class) {
                return value instanceof Number ? ((Number) value).doubleValue() : Double.parseDouble(value.toString());
            }
            if (target == String.class) return value.toString();
        } catch (NumberFormatException ignored) { }
        return null;
    }
}
