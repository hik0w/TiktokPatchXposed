package com.golda.patchertiktok;

import com.golda.patchertiktok.I18n.S;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Human-readable titles and short descriptions for TikTok A/B flags:
 * - Curated Russian and English descriptions (plus useful value hints) for popular flags.
 * - Clean category + readable title fallback for all other flags in TikTok's 21k+ registry.
 * Search in the A/B lab matches both flag keys and these descriptions.
 */
final class AbLabCatalog {
    static final class Entry {
        final String en;
        final String ru;
        final String shortEn, shortRu;
        final S group;

        Entry(S group, String shortEn, String shortRu, String en, String ru) {
            this.group = group;
            this.shortEn = shortEn;
            this.shortRu = shortRu;
            this.en = en;
            this.ru = ru;
        }

        String text(boolean russian) {
            return russian ? ru : en;
        }
    }

    private static final Map<String, Entry> FEATURED = new LinkedHashMap<>();

    static {
        // Playback & Feed
        add(S.GROUP_PLAYBACK, "feed_support_3x_speed", "Speed 3x", "Скорость 3x",
                "3x playback speed in speed menu",
                "Скорость 3x в меню воспроизведения");
        add(S.GROUP_PLAYBACK, "long_press_speed_up_enable", "Hold to speed up", "Ускорение при удержании",
                "Hold screen edges to play at 2x speed",
                "Удержание края экрана для ускорения 2x");
        add(S.GROUP_PLAYBACK, "long_press_speed_up_lock", "Lock 2x speed", "Фиксация скорости 2x",
                "Lock 2x speed on long-press (120 = on)",
                "Фиксация скорости 2x при удержании (120 = вкл)");
        add(S.GROUP_PLAYBACK, "fyp_auto_scroll", "Auto scroll", "Автопрокрутка",
                "TikTok's built-in For You auto-scroll (1 = on)",
                "Встроенная автопрокрутка ленты (1 = вкл)");
        add(S.GROUP_PLAYBACK, "enable_pip_feed", "Picture in picture", "Картинка в картинке",
                "Picture-in-Picture floating feed window (1 = on)",
                "Картинка в картинке (PiP) для ленты (1 = вкл)");
        add(S.GROUP_PLAYBACK, "enable_pip_feed_pad", "Picture in picture on tablets", "Мини-плеер на планшете",
                "Picture-in-Picture floating window on tablets (1 = on)",
                "Картинка в картинке (PiP) на планшетах (1 = вкл)");
        add(S.GROUP_PLAYBACK, "background_play_enable", "Background playback", "Фоновое воспроизведение",
                "Background audio playback experiment (1 = on)",
                "Эксперимент фонового воспроизведения (1 = вкл)");
        add(S.GROUP_PLAYBACK, "feed_title_timestamp_trial", "Post date", "Дата публикации",
                "Show upload date next to caption (v3 = on)",
                "Дата публикации рядом с описанием (v3 = вкл)");
        add(S.GROUP_PLAYBACK, "feed_long_press_panel_support_all_type", "Long-press menu", "Меню при удержании",
                "Full long-press menu on all post types",
                "Полное меню долгого нажатия на любых постах");
        add(S.GROUP_PLAYBACK, "long_press_quick_comment", "Quick reactions", "Быстрые реакции",
                "Quick emoji bar on comment long-press (1 = on, 0 = off)",
                "Быстрые эмодзи при удержании комментария (1 = вкл, 0 = выкл)");
        add(S.GROUP_PLAYBACK, "enable_favorite_long_click", "Hold to choose a collection", "Выбор коллекции",
                "Collections sheet on Favorite long-press (2 = on, 0 = off)",
                "Выбор коллекции при удержании Избранного (2 = вкл, 0 = выкл)");
        add(S.GROUP_PLAYBACK, "enable_self_repost", "Repost your videos", "Репост своих видео",
                "Allow reposting your own videos (1 = on)",
                "Разрешить репост собственных видео (1 = вкл)");
        add(S.GROUP_PLAYBACK, "offline_mode_enable", "Offline videos", "Офлайн-видео",
                "Offline videos mode in TikTok",
                "Режим офлайн-видео в TikTok");
        add(S.GROUP_PLAYBACK, "enable_danmaku_landscape", "Landscape scrolling comments", "Бегущие комментарии",
                "Scrolling comments (Danmaku) in landscape",
                "Бегущие комментарии (Danmaku) в горизонтальном режиме");

        // Comments
        add(S.AB_COMMENTS, "tt_comment_double_tap_to_like", "Double tap to like a comment", "Двойной тап по комментарию",
                "Double-tap a comment to like it (JSON)",
                "Двойной тап по комментарию для лайка (JSON)");
        add(S.AB_COMMENTS, "tt_comment_repost_interaction", "Repost with a comment", "Репост с комментарием",
                "Repost videos with your own comment (1 = on)",
                "Репост видео со своим комментарием (1 = вкл)");
        add(S.AB_COMMENTS, "repost_support_reply", "Replies to reposts", "Ответы на репосты",
                "Allow replying to comment reposts (1 = on)",
                "Разрешить ответы на репосты с комментарием (1 = вкл)");
        add(S.AB_COMMENTS, "repost_support_digg", "Likes on reposts", "Лайки на репостах",
                "Allow liking comment reposts (1 = on)",
                "Разрешить лайки на репостах с комментарием (1 = вкл)");
        add(S.AB_COMMENTS, "comment_multi_photo_group", "Multiple photos per comment", "Несколько фото в комментарии",
                "Multiple photos in one comment (2 = up to 9 photos)",
                "Несколько фото в комментарии (2 = до 9 фото)");
        add(S.AB_COMMENTS, "audio_comment_publish", "Voice comments", "Голосовые комментарии",
                "Record and post voice comments (1 = on)",
                "Запись и отправка голосовых комментариев (1 = вкл)");
        add(S.AB_COMMENTS, "comment_enable_live_photo", "Live Photos in comments", "Живые фото в комментариях",
                "Post Live Photos in comments (1 = on)",
                "Отправка Live Photo в комментариях (1 = вкл)");
        add(S.AB_COMMENTS, "comment_by_shooting", "Camera in comments", "Камера в комментариях",
                "Shoot photo/video directly from comments (1 = on)",
                "Съёмка фото/видео прямо из комментариев (1 = вкл)");
        add(S.AB_COMMENTS, "comment_sort_opt_style", "Sort comments", "Сортировка комментариев",
                "Full comment sorting options (2 = all options)",
                "Полное меню сортировки комментариев (2 = все варианты)");
        add(S.AB_COMMENTS, "comment_hate_opt", "Comment dislike button", "Дизлайк комментария",
                "Updated dislike button in comments (1 = on)",
                "Обновлённая кнопка дизлайка в комментариях (1 = вкл)");
        add(S.AB_COMMENTS, "tt_comment_hate_animation_opt", "Dislike animation", "Анимация дизлайка",
                "Comment dislike animation style (2 = new)",
                "Анимация дизлайка комментария (2 = новая)");
        add(S.AB_COMMENTS, "add_comments_to_favorites", "Save comments", "Комментарии в избранном",
                "Save comments to Favorites (3 = on)",
                "Сохранение комментариев в Избранное (3 = вкл)");
        add(S.AB_COMMENTS, "comment_auto_translation_enabled", "Translate button", "Кнопка перевода",
                "Show native translate button on foreign comments",
                "Встроенная кнопка перевода иностранных комментариев");
        add(S.AB_COMMENTS, "comment_auto_translation_consumer_style", "Comment translation menu", "Меню перевода комментариев",
                "Comment translate UI style (2 = with 'Translate all')",
                "Стиль перевода комментариев (2 = с «Перевести все»)");
        add(S.AB_COMMENTS, "comment_auto_translation_not_translate_by_default", "Translate on tap", "Перевод по нажатию",
                "Keep comments untranslated until you tap Translate",
                "Не переводить комментарии автоматически до нажатия");
        add(S.AB_COMMENTS, "long_comment_show_all_enable", "Expand long comments", "Длинные комментарии",
                "Expand long comments completely in one tap",
                "Разворачивать длинные комментарии целиком одним нажатием");

        // Emojis
        add(S.AB_COMMENTS, "tt_cmt_new_emoji", "Emoji in comments", "Эмодзи в комментариях",
                "TikTok's new emoji set in comments (0 = classic)",
                "Новые эмодзи TikTok в комментариях (0 = обычные)");
        add(S.AB_COMMENTS, "tt_repost_new_emoji", "Emoji on reposts", "Эмодзи в репостах",
                "TikTok's new emoji set in reposts (0 = classic)",
                "Новые эмодзи TikTok в репостах (0 = обычные)");
        add(S.AB_PROFILE_CHATS, "tt_im_new_emoji", "Emoji in chats", "Эмодзи в чатах",
                "TikTok's new emoji set in chats (0 = classic)",
                "Новые эмодзи TikTok в чатах (0 = обычные)");
        add(S.AB_PROFILE_CHATS, "im_story_use_new_emoji", "Emoji in stories", "Эмодзи в историях",
                "TikTok's new emoji set in stories (0 = classic)",
                "Новые эмодзи TikTok в историях (0 = обычные)");

        // Profile
        add(S.AB_PROFILE_CHATS, "profile_left_align", "Left-aligned profile", "Выравнивание профиля",
                "Left-aligned new profile layout (1 = on)",
                "Новый профиль с выравниванием по левому краю (1 = вкл)");
        add(S.AB_PROFILE_CHATS, "profile_left_align_ab_group", "Profile layout", "Оформление профиля",
                "New profile layout variant (11 = latest)",
                "Вариант нового дизайна профиля (11 = новейший)");
        add(S.AB_PROFILE_CHATS, "profile_bg_in_allow_list", "Profile background", "Фон профиля",
                "Enable profile background banners (1 = on)",
                "Включить фоновые баннеры в профиле (1 = вкл)");
        add(S.AB_PROFILE_CHATS, "profile_bg_enable_consumption_group", "Banners on other profiles", "Баннеры в чужих профилях",
                "Show profile banners for everyone (3 = on)",
                "Показывать баннеры на чужих профилях (3 = вкл)");
        add(S.AB_PROFILE_CHATS, "tux_profile_icon_update", "Profile icons", "Значки профиля",
                "Updated profile icons (1 = on)",
                "Обновлённые иконки профиля (1 = вкл)");
        add(S.AB_PROFILE_CHATS, "profile_left_align_pronouns", "Profile pronouns", "Местоимения в профиле",
                "Show pronouns in left-aligned profile (1 = on)",
                "Отображение местоимений в профиле (1 = вкл)");

        // Chats & Inbox
        add(S.AB_PROFILE_CHATS, "inbox_bb_archive_enable", "Chat archive", "Архив чатов",
                "Chat archive folder in Inbox (1 = on)",
                "Папка архива чатов во Входящих (1 = вкл)");
        add(S.AB_PROFILE_CHATS, "im_voice_message_transcript", "Voice transcripts", "Расшифровка голосовых",
                "Voice message transcription in chats",
                "Расшифровка голосовых сообщений в чатах");

        // Camera & Upload
        add(S.AB_CAMERA, "enable_4k_import_benchmark", "4K video import", "Импорт видео в 4K",
                "Allow picking 4K videos from gallery",
                "Разрешить выбор 4K-видео из галереи");
        add(S.AB_CAMERA, "studio_enable_upload_source_file_directly", "Direct video upload", "Загрузка без перекодировки",
                "Upload unedited videos directly without re-encoding",
                "Загружать необработанные видео напрямую без перекодировки");
        add(S.AB_CAMERA, "studio_enable_ve_copy_with_metadata", "Keep metadata", "Сохранение метаданных",
                "Preserve source metadata on direct upload",
                "Сохранять метаданные исходника при прямой загрузке");
        add(S.AB_CAMERA, "studio_publish_limit_hashtag_switch", "Hashtag limit", "Ограничение хештегов",
                "Enforce hashtag limit when publishing (false = no limit)",
                "Ограничение числа хештегов при публикации (false = без лимита)");
        add(S.AB_CAMERA, "studio_publish_hashtag_max_limit", "Hashtags per post", "Число хештегов",
                "Maximum hashtags per post (e.g. 999)",
                "Максимум хештегов в посте (например, 999)");
        add(S.AB_CAMERA, "camera_teleprompter_mode", "Teleprompter", "Телесуфлёр",
                "Teleprompter mode in TikTok camera (1 = on)",
                "Режим телесуфлёра в камере TikTok (1 = вкл)");
        add(S.AB_CAMERA, "video_capture_green_screen_standalone", "Green screen", "Хромакей",
                "Standalone Green Screen button in camera",
                "Отдельная кнопка хромакея (Green Screen) в камере");

        // Ads & Startup
        add(S.AB_OTHER, "enable_normal_splash_ad", "Startup ads", "Реклама при запуске",
                "Startup splash ads (false = off)",
                "Реклама на экране запуска (false = выкл)");
        add(S.AB_OTHER, "enable_normal_splash_ad_ab", "Startup ad experiment", "Вариант стартовой рекламы",
                "Startup splash ads A/B gate (false = off)",
                "A/B-переключатель рекламы при запуске (false = выкл)");
        add(S.AB_OTHER, "splash_ad_enable", "Splash screen ads", "Реклама на заставке",
                "Enable splash screen ads (false = off)",
                "Показывать рекламу при запуске (false = выкл)");
        add(S.AB_OTHER, "aweme_splash_first_launch_enabled", "First launch ads", "Реклама при первом запуске",
                "First-launch splash ads (false = off)",
                "Реклама при первом запуске (false = выкл)");
        add(S.AB_OTHER, "pipo_disable_quic_switch", "Disable QUIC for payments", "Отключить QUIC для платежей",
                "Disable QUIC in payment network stack",
                "Отключить QUIC в платёжном сетевом стеке");
    }

    private static final String[][] PREFIXES = {
            {"live:", "LIVE", "LIVE"},
            {"live_", "LIVE", "LIVE"},
            {"ttlive_", "LIVE", "LIVE"},
            {"webcast_", "LIVE", "LIVE"},
            {"comment_", "Comments", "Комментарии"},
            {"tt_cmt_", "Comments", "Комментарии"},
            {"tt_comment_", "Comments", "Комментарии"},
            {"repost_", "Reposts", "Репосты"},
            {"tt_repost_", "Reposts", "Репосты"},
            {"im_", "Chats", "Чаты"},
            {"dm_", "Chats", "Чаты"},
            {"inbox_", "Inbox", "Входящие"},
            {"story_", "Stories", "Истории"},
            {"stories_", "Stories", "Истории"},
            {"profile_", "Profile", "Профиль"},
            {"user_", "Profile", "Профиль"},
            {"studio_", "Upload & Editor", "Камера и загрузка"},
            {"camera_", "Camera", "Камера"},
            {"creative_", "Camera & Effects", "Камера и эффекты"},
            {"effect_", "Effects", "Эффекты"},
            {"ame_", "Effects", "Эффекты"},
            {"ve_", "Video Engine", "Видеодвижок"},
            {"feed_", "Feed", "Лента"},
            {"fyp_", "For You", "Рекомендации"},
            {"aweme_", "Feed", "Лента"},
            {"search_", "Search", "Поиск"},
            {"player_", "Player", "Плеер"},
            {"simkit_", "Player", "Плеер"},
            {"video_", "Video", "Видео"},
            {"audio_", "Audio", "Аудио"},
            {"music_", "Music", "Музыка"},
            {"photo_", "Photos", "Фото"},
            {"offline_", "Offline", "Офлайн"},
            {"share_", "Share", "Поделиться"},
            {"download_", "Downloads", "Скачивание"},
            {"splash_", "Startup", "Запуск"},
            {"ad_", "Ads", "Реклама"},
            {"ads_", "Ads", "Реклама"},
            {"anole_", "Ads", "Реклама"},
            {"ecom_", "Shop", "Магазин"},
            {"ec_", "Shop", "Магазин"},
            {"shop_", "Shop", "Магазин"},
            {"tako_", "Tako AI", "Tako ИИ"},
            {"ai_", "AI", "ИИ"},
            {"push_", "Notifications", "Уведомления"},
            {"notification_", "Notifications", "Уведомления"},
            {"login_", "Account & Login", "Аккаунт и вход"},
            {"account_", "Account", "Аккаунт"},
            {"location_", "Location", "Геолокация"},
            {"privacy_", "Privacy", "Приватность"},
            {"pns_", "Privacy & Safety", "Приватность"},
            {"tux_", "UI", "Интерфейс"},
            {"ui_", "UI", "Интерфейс"},
            {"tab_", "Tabs", "Вкладки"},
            {"top_tab_", "Tabs", "Вкладки"},
            {"bottom_tab_", "Tabs", "Вкладки"},
            {"fyp_tab_", "Tabs", "Вкладки"},
            {"lynx_", "Web & Lynx", "Web и Lynx"},
            {"hybrid_", "Web & Hybrid", "Web и Hybrid"},
            {"network_", "Network", "Сеть"},
            {"ttnet_", "Network", "Сеть"},
            {"cronet_", "Network", "Сеть"},
            {"android_", "Android", "Android"},
    };

    private static final String[] ACRONYMS = {
            "UI", "AI", "HD", "4K", "2K", "3X", "2X", "PIP", "IM", "DM", "LIVE", "FYP",
            "FPS", "HDR", "H264", "HEVC", "QUIC", "TCP", "UDP", "URL", "SDK", "API",
            "JSON", "HTML", "WEB", "CPU", "GPU", "RAM", "ANR", "OOM", "ID", "UID",
            "SIM", "VPN", "DNS", "CDN", "AB", "QA", "VE", "PNS", "BTM", "CTA", "TT"
    };

    private AbLabCatalog() { }

    private static void add(S group, String key, String shortEn, String shortRu, String en, String ru) {
        FEATURED.put(key, new Entry(group, shortEn, shortRu, en, ru));
    }

    /** Keep translated list titles separate from detailed value hints and exact internal names. */
    static String shortLabel(String key, String description) {
        Entry entry = FEATURED.get(key);
        if (entry == null) return description;
        if (entry.ru.equals(description)) return entry.shortRu;
        if (entry.en.equals(description)) return entry.shortEn;
        return description;
    }

    static boolean isFeatured(String key) {
        return key != null && FEATURED.containsKey(key);
    }

    static Map<String, Entry> featured() {
        return Collections.unmodifiableMap(FEATURED);
    }

    /**
     * Returns a concise human-readable title/description for any flag key:
     * exact curated description when known, otherwise "Category · Readable words".
     */
    static String describe(String key, Locale locale) {
        if (key == null || key.isEmpty()) return "";
        boolean ru = isRussian(locale);
        Entry curated = FEATURED.get(key);
        if (curated != null) return curated.text(ru);

        String lower = key.toLowerCase(Locale.ROOT);
        String category = null;
        String rest = key;
        for (String[] p : PREFIXES) {
            if (lower.startsWith(p[0])) {
                category = ru ? p[2] : p[1];
                rest = key.substring(p[0].length());
                break;
            }
        }
        String readable = humanize(rest.isEmpty() ? key : rest);
        return category != null ? category + " · " + readable : readable;
    }

    private static boolean isRussian(Locale locale) {
        if (locale == null) return false;
        String lang = locale.getLanguage();
        return "ru".equals(lang) || "be".equals(lang) || "kk".equals(lang) || "uk".equals(lang);
    }

    /** Generated labels contain only words already in the key and an optional localized
     * category. Reject impossible matches before splitting and formatting thousands of labels.
     * The final comparison still checks the exact description, including punctuation. */
    static final class TitleQuery {
        private final String[] terms;
        private final String[][] prefixes;

        TitleQuery(String query, Locale locale) {
            terms = query.split("[\\s·]+");
            prefixes = new String[terms.length][];
            int column = isRussian(locale) ? 2 : 1;
            for (int i = 0; i < terms.length; i++) {
                java.util.List<String> matching = new java.util.ArrayList<>();
                for (String[] row : PREFIXES) {
                    if (containsText(row[column], terms[i])) matching.add(row[0]);
                }
                prefixes[i] = matching.toArray(new String[0]);
            }
        }

        boolean possible(String key) {
            terms: for (int i = 0; i < terms.length; i++) {
                if (containsText(key, terms[i])) continue;
                for (String prefix : prefixes[i]) {
                    if (key.regionMatches(true, 0, prefix, 0, prefix.length())) continue terms;
                }
                return false;
            }
            return true;
        }
    }

    /** Allocation-free case-insensitive search for flag names, including camelCase. */
    static boolean containsText(String text, String query) {
        if (query.isEmpty()) return true;
        char first = query.charAt(0);
        char upper = Character.toUpperCase(first);
        int last = text.length() - query.length();
        for (int i = 0; i <= last; i++) {
            char current = text.charAt(i);
            if ((current == first || current == upper || (current > 127 && Character.toLowerCase(current) == first))
                    && text.regionMatches(true, i, query, 0, query.length())) return true;
        }
        return false;
    }

    /** Search each typed source separately. Do not match the type prefix or join adjacent fields. */
    static boolean valueContains(String typed, String query) {
        if (typed == null || query == null || query.isEmpty()) return false;
        int first = typed.length() >= 2 && typed.charAt(1) == ':' ? 2 : 0;
        int end = typed.length() - query.length();
        for (int i = first; i <= end; i++) {
            if (typed.regionMatches(true, i, query, 0, query.length())) return true;
        }
        return false;
    }

    private static final java.util.regex.Pattern CAMEL = java.util.regex.Pattern.compile("([a-z0-9])([A-Z])");
    private static final java.util.regex.Pattern SPACES = java.util.regex.Pattern.compile("\\s+");

    static String humanize(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        // Split snake_case, kebab-case, colons and camelCase boundaries into clean words.
        String spaced = CAMEL.matcher(raw.replace(':', ' ').replace('_', ' ').replace('-', ' ')).replaceAll("$1 $2");
        String[] parts = SPACES.split(spaced.trim());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String w = parts[i];
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            String upper = w.toUpperCase(Locale.ROOT);
            if (isAcronym(upper)) {
                out.append(upper);
            } else if (i == 0) {
                out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
            } else {
                out.append(w.toLowerCase(Locale.ROOT));
            }
        }
        return out.toString();
    }

    private static boolean isAcronym(String word) {
        for (String a : ACRONYMS) if (a.equals(word)) return true;
        return false;
    }
}
