package com.golda.patchertiktok;

import java.util.Collection;

/**
 * What a video is, read from TikTok's own (unobfuscated) video model: paid or shop content,
 * an AI label, and the fields the user's own filter looks at. Search results get the same
 * treatment for their ad cards.
 */
final class ContentFilter {
    private static final String SEARCH_ITEM = "com.ss.android.ugc.aweme.search.pages.result.topsearch.core.model.SearchMixFeed";

    private ContentFilter() { }

    /** Paid series and videos selling products (TikTok Shop showcases, product links). */
    static boolean isPromo(Object aweme) {
        if (aweme == null) return false;
        if (Reflect.callBoolean(aweme, "isPaidContent")) return true;
        Object products = Reflect.call(aweme, "getProductsInfo");
        if (products instanceof Collection && !((Collection<?>) products).isEmpty()) return true;
        Object count = Reflect.call(aweme, "getProductsCount");
        if (count instanceof Number && ((Number) count).longValue() > 0) return true;
        return Reflect.call(aweme, "getOutflowProductData") != null
                || Reflect.call(aweme, "getEcomAnchorViewObject") != null;
    }

    /** Labelled as AI-generated, by the creator or by TikTok's moderation. */
    static boolean isAi(Object aweme) {
        if (aweme == null) return false;
        Object info = Reflect.call(aweme, "getAigcInfo");
        if (info != null) {
            if (Reflect.getBoolean(info, "createByAI")) return true;
            Object label = Reflect.call(info, "getAIGCLabelType");
            if (label instanceof Number && ((Number) label).intValue() > 0) return true;
        }
        Object moderation = Reflect.call(aweme, "getModerationAigcInfo");
        if (moderation != null) {
            Object label = Reflect.get(moderation, "moderationAigcLabelType");
            if (label instanceof Number && ((Number) label).intValue() > 0) return true;
        }
        return false;
    }

    enum Match { KEEP, HIDE, BLOCK_COUNTRY }

    /** Country exclusions must win even if a soft rule (age, likes, etc.) also matches. */
    static Match match(Object aweme, FilterRules rules) {
        if (aweme == null) return Match.KEEP;
        boolean countries = rules.hasCountries();
        Object author = countries ? PostRegion.author(aweme) : null;
        if (countries && PostRegion.blocked(aweme, author, rules)) return Match.BLOCK_COUNTRY;
        // Every model lookup is a host call. Only read data required by an active rule.
        if (rules.minLikes > 0 || rules.minViews > 0) {
            Object statistics = Reflect.call(aweme, "getStatistics");
            if (statistics != null) {
                if (rules.minLikes > 0 && rules.hidesLikes(number(Reflect.call(statistics, "getDiggCount")))) return Match.HIDE;
                if (rules.minViews > 0 && rules.hidesViews(number(Reflect.call(statistics, "getPlayCount")))) return Match.HIDE;
            }
        }
        if (rules.hasAuthors()) {
            if (!countries) author = PostRegion.author(aweme);
            if (author != null && (rules.hidesAuthor(string(Reflect.call(author, "getUniqueId")))
                    || rules.hidesAuthor(string(Reflect.call(author, "getNickname"))))) return Match.HIDE;
        }
        if (!rules.hasWords()) return Match.KEEP;
        if (rules.hidesDescription(string(Reflect.call(aweme, "getDesc")))) return Match.HIDE;
        Object extras = Reflect.call(aweme, "getTextExtra");
        if (extras instanceof Collection) {
            for (Object extra : (Collection<?>) extras) {
                if (rules.hidesHashtag(string(Reflect.call(extra, "getHashTagName")))) return Match.HIDE;
            }
        }
        return Match.KEEP;
    }

    /**
     * Search results mix videos with ad cards (sponsored results, brand zones, AI ad cards).
     * Their getters return nothing, so TikTok skips those cards; sponsored or selling videos stop
     * counting as videos.
     */
    static void installSearch(ClassLoader loader) {
        Class<?> item = Hooks.findClass(SEARCH_ITEM, loader);
        if (item == null) {
            RuntimeLog.log("search ads filter unavailable");
            return;
        }
        Hooks.Hook none = new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (Prefs.on(Prefs.PROMO)) param.setResult(null);
            }
        };
        int hooks = 0;
        for (String name : new String[]{"getPreciseAd", "getAiAdCard", "getBrandZoneCard"}) {
            try {
                Hooks.hookAll(item, name, none);
                hooks++;
            } catch (Throwable ignored) { }
        }
        Hooks.Hook video = new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (!Prefs.on(Prefs.PROMO)) return;
                Object aweme = Reflect.get(param.thisObject, "aweme");
                if (FeedFilter.isAd(aweme) || isPromo(aweme)) {
                    param.setResult(param.getResult() instanceof Boolean ? Boolean.FALSE : null);
                }
            }
        };
        for (String name : new String[]{"getAweme", "isAweme", "isVisualSearchAweme"}) {
            try {
                Hooks.hookAll(item, name, video);
                hooks++;
            } catch (Throwable ignored) { }
        }
        RuntimeLog.log("search ads filter: hooks=" + hooks);
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : -1;
    }

    private static String string(Object value) {
        return value instanceof String ? (String) value : null;
    }
}
