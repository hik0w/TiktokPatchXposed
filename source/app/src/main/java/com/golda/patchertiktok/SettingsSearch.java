package com.golda.patchertiktok;

import java.util.Locale;
import java.text.Normalizer;

import com.golda.patchertiktok.I18n.S;

/** Search index for one settings screen. Build it once with the current app language. */
final class SettingsSearch {
    private static final String[] EMPTY = {};
    private final String text;

    SettingsSearch(String key, String... labels) {
        StringBuilder all = new StringBuilder(aliases(key));
        for (String label : labels) if (label != null) all.append(' ').append(label);
        text = normalize(all.toString());
    }

    /** Convert separators and accents in one pass. Keep Ukrainian and other non-Latin
     * letters intact, and do not split words at Arabic vowel marks. */
    static String normalize(String value) {
        String lower = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder(lower.length());
        boolean separator = false;
        for (int i = 0; i < lower.length();) {
            int c = lower.codePointAt(i);
            i += Character.charCount(c);
            if (Character.getType(c) == Character.NON_SPACING_MARK || c == 0x640
                    || c == '\'' || c == '’' || c == 'ʼ') continue;
            if (!Character.isLetterOrDigit(c)) {
                separator = out.length() > 0;
                continue;
            }
            if (separator) out.append(' ');
            separator = false;
            if (c == 'ß') out.append("ss");
            else if (c == 'œ') out.append("oe");
            else if (c == 'æ') out.append("ae");
            else if (Character.isDigit(c)) out.append(Character.digit(c, 10));
            else out.appendCodePoint(fold(c));
        }
        return out.toString();
    }

    private static int fold(int c) {
        switch (c) {
            case 'ё': return 'е';
            case 'á': case 'à': case 'â': case 'ä': case 'ã': case 'ą': return 'a';
            case 'ć': case 'ç': return 'c';
            case 'é': case 'è': case 'ê': case 'ë': case 'ę': return 'e';
            case 'ğ': return 'g';
            case 'ı': case 'í': case 'ì': case 'î': case 'ï': return 'i';
            case 'ł': return 'l';
            case 'ń': case 'ñ': return 'n';
            case 'ó': case 'ò': case 'ô': case 'ö': case 'õ': return 'o';
            case 'ş': case 'ś': return 's';
            case 'ú': case 'ù': case 'û': case 'ü': return 'u';
            case 'ź': case 'ż': return 'z';
            case 'أ': case 'إ': case 'آ': return 'ا';
            default: return c;
        }
    }

    static String[] terms(String query) {
        // The create button is usually searched for by its symbol alone.
        String normalized = normalize(query == null ? "" : query.replace("+", " plus ").replace("＋", " plus "));
        return normalized.isEmpty() ? EMPTY : normalized.split(" ");
    }

    boolean matches(String[] terms) {
        for (String term : terms) if (!text.contains(term)) return false;
        return terms.length != 0;
    }

    /** Rows without their own entry in the switch list, in the same order as their section. */
    static S[] related(String key) {
        switch (key) {
            case Prefs.EXACT_TIME: return new S[]{S.EXACT_TIME_SECONDS};
            case Prefs.REMEMBER_SPEED: return new S[]{S.SPEEDS};
            case Prefs.EXTRA_GESTURES: return new S[]{S.HOLD_SPEED};
            case Prefs.AMOLED: return new S[]{S.FONT};
            case Prefs.RECAP: return new S[]{S.RECAP_OPEN};
            case Prefs.LIST_BAR: return new S[]{S.LIKED_VIDEOS, S.SAVED_VIDEOS, S.REPOSTED_VIDEOS};
            case Prefs.ACCENT: return new S[]{S.ACCENT_PICK};
            case Prefs.BURN_IN: return new S[]{S.BURN_IN_DIM, S.HIDE_PARTS, S.REFRESH_RATE, S.OVERLAY_OPACITY};
            case Prefs.QUALITY_PICKER: return new S[]{S.DL_PLACE};
            case Prefs.CUSTOM_FILTER: return new S[]{S.FILTER_SETUP};
            case Prefs.FILTER_LANGUAGE: return new S[]{S.FEED_LANGUAGES};
            case Prefs.OLD_VIDEOS: return new S[]{S.OLD_AGE};
            case Prefs.HD_UPLOAD: return new S[]{S.HD_BITRATE};
            case Prefs.PREFER_H264: return new S[]{S.QUALITY_WIFI, S.QUALITY_MOBILE};
            case Prefs.AB_LAB: return new S[]{S.AB_LAB_OPEN};
            case Prefs.AUTO_TRANSLATE: return new S[]{S.TRANSLATE_EXCLUDE};
            case Prefs.FEED_REGION_OWN: return new S[]{S.FEED_REGION};
            case Prefs.AUTO_STREAK: return new S[]{S.STREAK_TIME, S.STREAK_SEND, S.STREAK_RECIPIENTS};
            default: return NONE;
        }
    }

    private static final S[] NONE = {};

    /** The first visible prerequisite for a hidden or disabled result. Never changes a preference. */
    static S prerequisite(S title) {
        switch (title) {
            case REGION_LANGUAGE:
            case FEED_REGION_OWN:
            case FEED_REGION:
                if (Prefs.region().isEmpty()) return S.REGION;
                return title == S.FEED_REGION && !Prefs.on(Prefs.FEED_REGION_OWN) ? S.FEED_REGION_OWN : null;
            case EXACT_TIME_SECONDS: return Prefs.on(Prefs.EXACT_TIME) ? null : S.EXACT_TIME;
            case ACCENT_PICK: return Prefs.on(Prefs.ACCENT) ? null : S.ACCENT;
            case BURN_IN_DIM: return Prefs.on(Prefs.BURN_IN) ? null : S.BURN_IN;
            case FILTER_SETUP: return Prefs.on(Prefs.CUSTOM_FILTER) ? null : S.CUSTOM_FILTER;
            case FEED_LANGUAGES: return Prefs.on(Prefs.FILTER_LANGUAGE) ? null : S.FILTER_LANGUAGE;
            case OLD_AGE: return Prefs.on(Prefs.OLD_VIDEOS) ? null : S.OLD_VIDEOS;
            case HD_BITRATE: return Prefs.on(Prefs.HD_UPLOAD) ? null : S.HD_UPLOAD;
            case HOLD_SPEED: return Prefs.on(Prefs.EXTRA_GESTURES) ? null : S.EXTRA_GESTURES;
            case AB_LAB_OPEN: return Prefs.on(Prefs.AB_LAB) ? null : S.AB_LAB;
            case TRANSLATE_EXCLUDE: return Prefs.on(Prefs.AUTO_TRANSLATE) ? null : S.AUTO_TRANSLATE;
            case STREAK_TIME:
            case STREAK_SEND:
            case STREAK_RECIPIENTS: return Prefs.on(Prefs.AUTO_STREAK) ? null : S.AUTO_STREAK;
            default: return null;
        }
    }

    static String prerequisiteHint(S parent) {
        if (parent == null) return "";
        if (parent == S.REGION) return I18n.get(S.SEARCH_REGION_FIRST);
        return String.format(I18n.locale(), I18n.get(S.SEARCH_ENABLE_FIRST), I18n.get(parent));
    }

    static SettingsSearch extra(S title, S section) {
        String words;
        switch (title) {
            case FONT: words = "шрифт шрифты начертание font typeface"; break;
            case HIDE_PARTS: words = "скрытые элементы кнопки видео скрыть интерфейс hidden elements buttons"; break;
            case OVERLAY_OPACITY: words = "прозрачность непрозрачность кнопок opacity transparency"; break;
            case DOUBLE_TAP_ACTION:
                words = I18n.get(S.NO_DOUBLE_TAP_LIKE) + " " + I18n.get(S.DOUBLE_TAP_COMMENTS)
                        + " " + I18n.get(S.DOUBLE_TAP_LIKE) + " даблтап двойной тап лайк комментарии double tap like comments";
                break;
            case LIKED_VIDEOS: words = "лайки порядок сортировка сначала старые liked likes sort order oldest shuffle"; break;
            case SAVED_VIDEOS: words = "избранное закладки порядок сортировка сначала старые saved favorites favourites bookmarks sort order oldest shuffle"; break;
            case REPOSTED_VIDEOS: words = "репосты порядок сортировка сначала старые reposts reposted sort order oldest shuffle"; break;
            case REPOST_PURGE: words = "удалить репосты очистить все репосты clear delete all reposts"; break;
            case SPEEDS: words = "скорости воспроизведения скорость плеер playback speeds"; break;
            case HOLD_SPEED: words = "удержание ускорение при зажатии край экрана 2x 3x speed hold boost edge"; break;
            case ACCENT_PICK: words = "выбрать цвет акцент палитра color colour palette"; break;
            case REFRESH_RATE: words = "герц частота hz fps refresh rate"; break;
            case DL_PLACE: words = "куда сохранять папка загрузки путь download folder path"; break;
            case EXACT_TIME_SECONDS: words = "секунды время дата timestamp seconds"; break;
            case TRANSLATE_EXCLUDE: words = "исключения языки перевода не переводить комментарии languages skip exclude translation"; break;
            case OLD_AGE: words = "не старше свежие часы дни возраст видео hours days age limit"; break;
            case QUALITY_WIFI: words = "wifi wi-fi качество по сети"; break;
            case QUALITY_MOBILE: words = "сотовая сеть качество мобильный интернет cellular data"; break;
            case HD_BITRATE: words = "битрейт загрузки bitrate mbps"; break;
            case REGION: words = "регион страна region country"; break;
            case FEED_REGION: words = "регион страна ленты рекомендации feed region"; break;
            case FEED_LANGUAGES: words = "языки ленты выбрать добавить несколько видео рекомендации feed languages for you"; break;
            case UPDATE_CHECK: words = "проверка обновлений updates"; break;
            case BACKUP_EXPORT: words = "экспорт резервная копия сохранить настройки backup export"; break;
            case BACKUP_IMPORT: words = "импорт из файла восстановить настройки backup import restore"; break;
            case STATUS_TITLE: words = "диагностика состояние функций работоспособность status diagnostics"; break;
            case BUG_REPORT: words = "отчёт об ошибке лог журнал bug report log"; break;
            default: words = "";
        }
        return new SettingsSearch("", I18n.get(title), I18n.get(section), words);
    }

    private static String aliases(String key) {
        switch (key) {
            case Prefs.HIDE_PHOTOS: return "карусель слайдшоу слайды фотопосты фото carousel slideshow photos photo mode";
            case Prefs.AUTHOR_REGION: return "страна автора флаг country flag";
            case Prefs.RECAP: return "статистика время просмотра любимые авторы stats statistics wrapped screen time top creators distance";
            case Prefs.LIST_BAR: return "порядок сначала старые случайный поиск дата sort order oldest newest random shuffle search date favorites likes";
            case Prefs.FILTER_LANGUAGE: return "рекомендации скрыть другие языки язык регион фильтр видео hide language filter feed for you fyp";
            case Prefs.AB_LAB: return "разработчик разработчиков эксперименты аб флаги ab flags a/b developer experiments";
            case Prefs.REGION_DETAILS: return "флаг подробности flag details";
            case Prefs.SEEKBAR: return "ползунок перемотка таймлайн шкала прогресса timeline seekbar scrub";
            case Prefs.EXACT_TIME: return "дата публикации время секунды date timestamp seconds";
            case Prefs.REMEMBER_SPEED: return "скорости плеер скорость воспроизведения playback speed";
            case Prefs.BIO_LINKS: return "био описание профиля открыть адрес браузер bio urls web links profile";
            case Prefs.AMOLED: return "oled amoled чёрная тема black dark mode";
            case Prefs.BURN_IN: return "oled выгорание burn in";
            case Prefs.NEW_PROFILE: return "подписки пропадают профиль баннеры follow unfollow profile layout banners";
            case Prefs.DIM_TOP_BAR: return "верхняя панель вкладки сверху яркость прозрачность dim top bar tabs";
            case Prefs.DIM_BOTTOM_BAR: return "нижняя панель кнопки снизу яркость прозрачность dim bottom bar tabs";
            case Prefs.HIDE_FRIENDS_TAB: return "нижняя панель друзья вкладка убрать скрыть hide friends tab bottom";
            case Prefs.HIDE_CREATE_TAB: return "нижняя панель кнопка плюс создать съёмка публикация убрать скрыть hide create plus post bottom";
            case Prefs.HIDE_SEEN: return "повторы просмотренные дубликаты watched seen duplicates";
            case Prefs.AUTO_SCROLL: return "автоскролл автолистание autoscroll auto scroll";
            case Prefs.CUSTOM_FILTER: return "слова фильтр хештеги фильтры keywords hashtags";
            case Prefs.BLOCK_HOLD_REPOST: return "случайный репост удержание сердца лайк quick repost long press heart like";
            case Prefs.EXTRA_GESTURES: case Prefs.EXTRA_FAVORITES: case Prefs.EXTRA_COMMENT_MEDIA:
            case Prefs.EXTRA_COMMENT_TOOLS: case Prefs.EXTRA_CHAT_ARCHIVE: case Prefs.EXTRA_BACKGROUND_PLAY:
            case Prefs.EXTRA_AUTO_SCROLL: case Prefs.EXTRA_FEED_DATE: return I18n.get(S.EXTRA_FEATURES);
            case Prefs.NO_WATERMARK: return "без водяного знака watermark";
            case Prefs.READ_ALL: return "прочитать всё входящие read all inbox";
            case Prefs.LIVE_RECORD: return "стрим трансляция запись эфира record live stream";
            case Prefs.AUTO_STREAK: return "огоньки огонёк streaks";
            case Prefs.AUTO_TRANSLATE: return "автоперевод перевод комментариев translate translation";
            case Prefs.PREFER_H264: return "слабый телефон нагрев батарея кодек h264 h.264 codec battery";
            case Prefs.NO_HDR: return "hdr яркость brightness";
            default: return "";
        }
    }
}
