package com.golda.patchertiktok;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


/** Removes ads, LIVE, "people you may know", paid/shop and AI videos, and the user's own filter matches from video lists. */
final class FeedFilter {
    private static final String SNAPSHOT = "com.golda.patchertiktok.cleanFeed";
    private static final String RECOMMENDED = "com.golda.patchertiktok.recommendedFeed";
    private static final String FEED_SOURCE = "com.ss.android.ugc.aweme.feed.FeedApiService";
    /** awemeType of the card TikTok makes itself, and cardInsertInfo.cardType of the server one. */
    private static final int FRIEND_CARD_TYPE = 4004;
    private static final int FRIEND_CARD_SERVER_TYPE = 49;
    private static final String FRIEND_CARD_TAG = "friend_recommend_card";
    private static final String[] POST_FIELDS = {"aweme", "mAweme", "item"};
    private static final String[] SUGGESTION_METHODS = {
            "getRelationTextKey", "getRecType", "getFriendTypeStr", "getLabelInfo", "getTabText", "getText", "getKey"};
    private static final String[] SUGGESTION_FIELDS = {
            "relationTextKey", "recType", "friendTypeStr", "labelInfo", "tabText", "text", "key"};

    /** Other screens that show video lists: following, friends, favorites, reposts, playlists, nearby. */
    private static final String[][] LIST_GETTERS = {
            {"com.ss.android.ugc.aweme.feed.module.FollowingInterestFeedResponse", "getAwemeList"},
            {"com.ss.android.ugc.aweme.relation.model.MaFUserVideoListResponse", "getAwemeList"},
            {"com.ss.android.ugc.aweme.footnote.detail.repo.FootNoteFeedItemList", "getItems"},
            {"com.ss.android.ugc.aweme.forward.model.ForwardItemList", "getItems"},
            {"com.ss.android.ugc.aweme.api.ArtistMusicAwemeResponse", "getAwemeList"},
            {"com.ss.android.ugc.aweme.music.model.FanSpotlightPickedVideosResponse", "getAwemeList"},
            {"com.ss.android.ugc.aweme.mix.model.MixCandidateVideosResponse", "getMixVideos"},
            {"com.ss.android.ugc.aweme.friendstab.api.FriendsFeedResponse", "getAwemeList"},
    };

    private FeedFilter() { }

    static void install(ClassLoader loader) {
        Class<?> feed = Hooks.findClass("com.ss.android.ugc.aweme.feed.model.FeedItemList", loader);
        if (feed != null) hookFeedItemList(feed);
        hookFeedSource(loader);
        hookRecommendationResults(loader);
        for (String[] getter : LIST_GETTERS) {
            Class<?> type = Hooks.findClass(getter[0], loader);
            if (type == null) continue;
            Hooks.hookAll(type, getter[1], new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (param.getResult() instanceof List<?>) param.setResult(filter((List<?>) param.getResult()));
                }
            });
        }
        hookAdFields(loader);
        RuntimeLog.log("feed filter installed" + (feed == null ? " (FeedItemList missing)" : ""));
    }

    private static void hookFeedItemList(Class<?> feed) {
        Hooks.hookAll(feed, "setItems", new Hooks.Hook() {
            @Override protected void before(Hooks.Call param) {
                if (param.args.length == 0 || !(param.args[0] instanceof List<?>)) return;
                Object revision = Prefs.revision();
                boolean forYou = recommended(param.thisObject);
                List<?> filtered = filter((List<?>) param.args[0], forYou, true);
                param.args[0] = filtered;
                remember(param.thisObject, filtered, forYou, revision);
            }
        });
        Hooks.hookAll(feed, "getItems", new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (!(param.getResult() instanceof List<?>)) return;
                List<?> items = (List<?>) param.getResult();
                Object cached = Hooks.getExtra(param.thisObject, SNAPSHOT);
                Object revision = Prefs.revision();
                boolean forYou = recommended(param.thisObject);
                if (cached instanceof Snapshot && ((Snapshot) cached).matches(items, forYou, revision)) return;
                List<?> filtered = filter(items, forYou);
                if (filtered != items) {
                    try {
                        Hooks.setField(param.thisObject, "items", filtered);
                    } catch (Throwable ignored) { }
                    param.setResult(filtered);
                }
                remember(param.thisObject, filtered, forYou, revision);
            }
        });
        Hooks.hookAll(feed, "setPreloadAds", new Hooks.Hook() {
            @Override protected void before(Hooks.Call param) {
                if (Prefs.on(Prefs.ADS) && param.args.length > 0) param.args[0] = Collections.emptyList();
            }
        });
        Hooks.hookAll(feed, "getPreloadAds", new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (Prefs.on(Prefs.ADS)) param.setResult(Collections.emptyList());
            }
        });
        Hooks.hookAll(feed, "setHasAd", new Hooks.Hook() {
            @Override protected void before(Hooks.Call param) {
                if (Prefs.on(Prefs.ADS) && param.args.length > 0) param.args[0] = false;
            }
        });
        Hooks.hookAll(feed, "isHasAd", new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (Prefs.on(Prefs.ADS)) param.setResult(false);
            }
        });
    }

    /** Mid-roll and in-video ad payloads that are not separate feed items. */
    private static void hookAdFields(ClassLoader loader) {
        Hooks.Hook zero = new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                if (!Prefs.on(Prefs.ADS)) return;
                Class<?> type = ((Method) param.method).getReturnType();
                if (type == int.class) param.setResult(0);
                else if (type == boolean.class) param.setResult(false);
                else if (!type.isPrimitive()) param.setResult(null);
            }
        };
        hookAll(loader, "com.ss.android.ugc.aweme.feed.model.AwemeRawAd", zero, "getRollType");
        hookAll(loader, "com.ss.android.ugc.aweme.commerce.AwemeCommerceStruct", zero, "getMidRollType", "isEnableMidRoll");
        hookAll(loader, "com.ss.android.ugc.aweme.feed.model.Aweme", zero, "getAdInfo", "getAdExtInfo");
    }

    private static void hookAll(ClassLoader loader, String className, Hooks.Hook hook, String... names) {
        Class<?> type = Hooks.findClass(className, loader);
        if (type == null) return;
        for (String name : names) {
            try {
                Hooks.hookAll(type, name, hook);
            } catch (Throwable ignored) { }
        }
    }

    /** Profiles, likes and other lists share FeedItemList; only For You pages come through the feed service. */
    private static void hookFeedSource(ClassLoader loader) {
        Class<?> service = Hooks.findClass(FEED_SOURCE, loader);
        if (service == null || Hooks.hookAll(service, "fetchFeedList", new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                Object list = param.getResult();
                if (list == null) return;
                Hooks.setExtra(list, RECOMMENDED, Boolean.TRUE);
                Object items = Reflect.get(list, "items");
                if (!(items instanceof List<?>)) return;
                Object revision = Prefs.revision();
                List<?> filtered = filter((List<?>) items, true, true);
                if (filtered != items) {
                    try {
                        Hooks.setField(list, "items", filtered);
                    } catch (Throwable ignored) { }
                }
                remember(list, filtered, true, revision);
            }
        }) == 0) {
            RuntimeLog.log("feed filter: For You source not found, only panel filtering is available");
        }
    }

    private static boolean recommended(Object list) {
        return Hooks.getExtra(list, RECOMMENDED) != null;
    }

    private static void remember(Object owner, List<?> items, boolean forYou, Object settings) {
        Hooks.setExtra(owner, SNAPSHOT, new Snapshot(items, forYou, settings));
    }

    /** TikTok can replace a post in-place without changing the list or its size. Check identity,
     * never model equality (a host equals() may compare IDs only). No reflective reads on a hit. */
    static final class Snapshot {
        private final List<?> items;
        private final Object[] entries;
        private final boolean forYou;
        private final Object settings;

        Snapshot(List<?> items, boolean forYou, Object settings) {
            this.items = items;
            this.entries = items.toArray();
            this.forYou = forYou;
            this.settings = settings;
        }

        boolean matches(List<?> current, boolean recommended, Object revision) {
            if (items != current || forYou != recommended || settings != revision
                    || entries.length != current.size()) return false;
            if (current instanceof java.util.RandomAccess) {
                for (int i = 0; i < entries.length; i++) if (entries[i] != current.get(i)) return false;
            } else {
                int i = 0;
                for (Object value : current) if (entries[i++] != value) return false;
            }
            return true;
        }
    }

    static List<?> filter(List<?> items) { return filter(items, false, false); }

    static List<?> filter(List<?> items, boolean recommended) { return filter(items, recommended, false); }

    /**
     * {@code recommended}: the main feed, where the age limit and the user's own filter also apply.
     * {@code incoming}: a page just arriving from TikTok. Only there are watched videos left out;
     * the list on screen is filtered again as it grows, and dropping the video being watched from
     * it would make the feed jump.
     */
    static List<?> filter(List<?> items, boolean recommended, boolean incoming) {
        if (items == null || items.isEmpty()) return items;
        boolean ads = Prefs.on(Prefs.ADS);
        boolean live = Prefs.on(Prefs.LIVE);
        boolean suggested = Prefs.on(Prefs.ACQUAINTANCES);
        boolean promo = Prefs.on(Prefs.PROMO);
        boolean ai = Prefs.on(Prefs.AI_CONTENT);
        boolean photos = recommended && Prefs.on(Prefs.HIDE_PHOTOS);
        FilterRules rules = recommended && Prefs.on(Prefs.CUSTOM_FILTER) ? Prefs.rules() : FilterRules.NONE;
        // Publication time is in seconds.
        long cutoff = recommended && Prefs.on(Prefs.OLD_VIDEOS)
                ? System.currentTimeMillis() / 1000 - Prefs.oldVideoSeconds() : 0;
        boolean seen = recommended && incoming && Prefs.on(Prefs.HIDE_SEEN);
        FeedLanguages languages = recommended ? FeedLanguages.active() : null;
        boolean custom = !rules.isEmpty();
        boolean personal = ai || photos || custom || languages != null || cutoff > 0 || seen;
        if (!ads && !live && !suggested && !promo && !personal) return items;
        ArrayList<Object> filtered = null;
        Object fallback = null;
        long fallbackTime = -1;
        for (int index = 0; index < items.size(); index++) {
            Object item = items.get(index);
            Object aweme = unwrap(item);
            boolean wrapped = item != aweme;
            boolean remove = (ads && (isAd(item) || (wrapped && isAd(aweme))))
                    || (live && (isLive(item) || (wrapped && isLive(aweme))))
                    || (suggested && isSuggestedAcquaintance(aweme))
                    || (promo && ContentFilter.isPromo(aweme));
            if (!remove && languages != null && languages.match(aweme) == FeedLanguages.Match.OTHER) remove = true;
            ContentFilter.Match match = !remove && custom
                    ? ContentFilter.match(aweme, rules) : ContentFilter.Match.KEEP;
            if (match == ContentFilter.Match.BLOCK_COUNTRY) remove = true;
            if (!remove && personal) {
                // Only a soft rejection is eligible for the empty-page fallback.
                long created = cutoff > 0 ? createTime(aweme) : 0;
                boolean chosen = (ai && ContentFilter.isAi(aweme))
                        || (photos && isPhotoPost(aweme))
                        || (cutoff > 0 && created > 0 && created < cutoff)
                        || match == ContentFilter.Match.HIDE
                        || (seen && SeenVideos.seen(aweme));
                if (chosen) {
                    remove = true;
                    // A kept item makes a fallback unnecessary for the rest of the page.
                    if (filtered == null ? index == 0 : filtered.isEmpty()) {
                        if (cutoff <= 0) created = createTime(aweme);
                        if (created > fallbackTime) {
                            fallbackTime = created;
                            fallback = item;
                        }
                    }
                }
            }
            if (remove) {
                if (filtered == null) {
                    filtered = new ArrayList<>(items.size());
                    for (int previous = 0; previous < index; previous++) filtered.add(items.get(previous));
                }
            } else if (filtered != null) {
                filtered.add(item);
            }
        }
        // Keep the newest soft rejection to avoid stalls. Never reinsert a language or country rejection.
        if (filtered != null && filtered.isEmpty() && fallback != null) filtered.add(fallback);
        return filtered != null ? filtered : items;
    }

    /** A cover alone can belong to a video. Only a populated photo-mode list identifies a post. */
    static boolean isPhotoPost(Object aweme) {
        Object info = Reflect.call(aweme, "getPhotoModeImageInfo");
        if (info == null) return false;
        Object images = Reflect.call(info, "getImageList");
        if (!(images instanceof List<?>) || ((List<?>) images).isEmpty()) {
            images = Reflect.call(info, "getPhotoModeImageList");
        }
        return images instanceof List<?> && !((List<?>) images).isEmpty();
    }

    private static long createTime(Object aweme) {
        Object value = Reflect.call(aweme, "getCreateTime");
        if (!(value instanceof Number)) value = Reflect.get(aweme, "createTime");
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    private static Object unwrap(Object item) {
        if (item == null) return null;
        for (String name : POST_FIELDS) {
            Object value = Reflect.get(item, name);
            if (value != null) return value;
        }
        return item;
    }

    static boolean isAd(Object item) {
        if (item == null) return false;
        if (Reflect.getBoolean(item, "isAd") || Reflect.callBoolean(item, "isAd")
                || Reflect.callBoolean(item, "isAdAweme") || Reflect.callBoolean(item, "isSoftAd")) return true;
        if (Reflect.call(item, "getAwemeRawAd") != null) return true;
        Object commerce = Reflect.call(item, "getCommerceVideoAuthInfo");
        if (commerce != null && Reflect.callBoolean(commerce, "isPseudoAd")
                && Reflect.call(commerce, "getPseudoAdData") != null) return true;
        return present(Reflect.get(item, "awemeRawAd")) || present(Reflect.get(item, "rawAd"));
    }

    private static boolean present(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).longValue() > 0;
        return value != null;
    }

    static boolean isLive(Object item) {
        if (item == null) return false;
        Object type = Reflect.call(item, "getAwemeType");
        if (type instanceof Number && ((Number) type).intValue() == 101) return true;
        if (Reflect.getBoolean(item, "isLive") || Reflect.callBoolean(item, "isLive")
                || Reflect.callBoolean(item, "isLiveReplay")) return true;
        // A LIVE room cell carries its room; an empty struct alone does not count.
        if (Reflect.call(Reflect.call(item, "getRoomFeedCellStruct"), "getNewLiveRoomData") != null) return true;
        return equalsIgnoreCase(Reflect.get(item, "contentType"), "live")
                || equalsIgnoreCase(Reflect.get(item, "content_type"), "live")
                || equalsIgnoreCase(Reflect.get(item, "schema"), "aweme://live");
    }

    private static boolean equalsIgnoreCase(Object value, String expected) {
        return value instanceof String && expected.equalsIgnoreCase((String) value);
    }

    /** The full-screen "People you may know" card: a TikTok-made item, or a server card of the same kind. */
    static boolean isFriendCard(Object aweme) {
        if (aweme == null) return false;
        Object type = Reflect.call(aweme, "getAwemeType");
        if (type instanceof Number && ((Number) type).intValue() == FRIEND_CARD_TYPE) return true;
        Object card = Reflect.call(aweme, "getCardInsertInfo");
        if (card == null) card = Reflect.get(aweme, "cardInsertInfo");
        if (card == null) return false;
        Object cardType = Reflect.call(card, "getCardType");
        if (!(cardType instanceof Number)) cardType = Reflect.get(card, "cardType");
        return cardType instanceof Number && ((Number) cardType).intValue() == FRIEND_CARD_SERVER_TYPE;
    }

    /**
     * TikTok also adds the card to an already loaded page by itself, without passing through
     * FeedItemList's setter. The method that does it is found by the tag it gives the card and its
     * shape (int, String, List, Function0) -> Pair; returning null there is TikTok's own "nothing inserted".
     * Install after Discovery.init.
     */
    static void installCardInsertion(ClassLoader loader) {
        java.util.Set<String> owners = new java.util.LinkedHashSet<>();
        for (String hit : Discovery.methodsUsing(FRIEND_CARD_TAG)) owners.add(hit.substring(0, hit.indexOf('#')));
        int hooked = 0;
        for (String owner : owners) {
            Class<?> type = Hooks.findClass(owner, loader);
            if (type == null) continue;
            for (Method method : Reflect.methods(type)) {
                Class<?>[] p = method.getParameterTypes();
                if (p.length != 4 || p[0] != int.class || p[1] != String.class || p[2] != List.class
                        || !"kotlin.jvm.functions.Function0".equals(p[3].getName())
                        || !"kotlin.Pair".equals(method.getReturnType().getName())) continue;
                try {
                    Hooks.hook(method, new Hooks.Hook() {
                        @Override protected void before(Hooks.Call param) {
                            if (Prefs.on(Prefs.ACQUAINTANCES)) param.setResult(null);
                        }
                    });
                    hooked++;
                } catch (Throwable ignored) { }
            }
        }
        RuntimeLog.log("friend card insertion: " + hooked + " hook(s)");
        installInsertions(loader);
    }

    private static final String PANEL = "com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel";
    private static final String RECOMMEND_PANEL = "com.ss.android.ugc.aweme.feed.panel.RecommendFeedFragmentPanel";

    static boolean forYouPanel(Object panel) {
        Object event = Reflect.call(panel, "getEventType");
        if (event != null && !"".equals(event)) return "homepage_hot".equals(event);
        return panel != null && RECOMMEND_PANEL.equals(panel.getClass().getName());
    }

    static List<?> filterInsertion(List<?> items, Object panel) {
        return filter(items, forYouPanel(panel), false);
    }

    /** Cached pages bypass the feed service. TikTok 48 hands refresh/load-more results to the
     * recommendation panel as (List, boolean), and has its own (int, List) insertion override.
     * Keep the host's hasMore and refresh callbacks intact even for an empty result. */
    private static void hookRecommendationResults(ClassLoader loader) {
        Class<?> panel = Hooks.findClass(RECOMMEND_PANEL, loader);
        if (panel == null) return;
        int hooked = 0;
        for (Method method : Reflect.methods(panel)) {
            if (method.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
            Class<?>[] p = method.getParameterTypes();
            if (p.length != 2) continue;
            boolean insert = p[0] == int.class && p[1] == List.class;
            if (!insert && !(p[0] == List.class && p[1] == boolean.class)) continue;
            if (Hooks.tryHook(method, new Hooks.Hook() {
                @Override protected void before(Hooks.Call call) {
                    int index = insert ? 1 : 0;
                    if (!(call.args[index] instanceof List<?>)) return;
                    List<?> items = (List<?>) call.args[index];
                    List<?> result = insert ? filterInsertion(items, call.thisObject)
                            : filterPanelPreferences(items, call.thisObject);
                    if (result == items) return;
                    if (insert && result.isEmpty()) call.setResult(null);
                    else call.args[index] = result;
                }
            })) hooked++;
        }
        RuntimeLog.log("For You result hooks: " + hooked);
    }

    /** Check the post again on delivery. The host can populate a cached model after getItems().
     * Only strict rules run here, so the current item is never dropped as already watched. */
    static List<?> filterPanelPreferences(List<?> items, Object panel) {
        if (items == null || items.isEmpty()) return items;
        FilterRules rules = Prefs.on(Prefs.CUSTOM_FILTER) ? Prefs.rules() : FilterRules.NONE;
        FeedLanguages languages = FeedLanguages.active();
        if ((languages == null && !rules.hasCountries()) || !forYouPanel(panel)) return items;
        ArrayList<Object> kept = null;
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            Object post = unwrap(item);
            if ((languages != null && languages.match(post) == FeedLanguages.Match.OTHER)
                    || (rules.hasCountries() && PostRegion.blocked(post, PostRegion.author(post), rules))) {
                if (kept == null) {
                    kept = new ArrayList<>(items.size());
                    for (int j = 0; j < i; j++) kept.add(items.get(j));
                }
            } else if (kept != null) {
                kept.add(item);
            }
        }
        return kept == null ? items : kept;
    }

    /**
     * TikTok also puts videos, LIVE rooms and cards into a feed that is already loaded, past
     * FeedItemList: the panel's insertItemList takes a payload holding the list (found by its
     * "fall to downgrade" log line), and a positional insert takes (int, List) (found by its
     * "not response for position" line). Both lists are filtered; an insert left empty is skipped.
     */
    private static void installInsertions(ClassLoader loader) {
        Class<?> panel = Hooks.findClass(PANEL, loader);
        if (panel == null) return;
        int hooked = 0;
        for (String hit : Discovery.methodsUsing("insertItemList fall to downgrade logic")) {
            for (Method method : own(panel, hit)) {
                if (method.getParameterCount() != 1 || method.getParameterTypes()[0].isPrimitive()) continue;
                Hooks.hook(method, new Hooks.Hook() {
                    @Override protected void before(Hooks.Call param) throws IllegalAccessException {
                        Object payload = param.args[0];
                        if (payload == null) return;
                        for (java.lang.reflect.Field field : Reflect.fields(payload.getClass())) {
                            if (field.getType() != List.class || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                            field.setAccessible(true);
                            Object value = field.get(payload);
                            if (!(value instanceof List<?>) || ((List<?>) value).isEmpty()) continue;
                            List<?> filtered = filterInsertion((List<?>) value, param.thisObject);
                            if (filtered == value) continue;
                            if (filtered.isEmpty()) {
                                param.setResult(null);
                                return;
                            }
                            field.set(payload, filtered);
                        }
                    }
                });
                hooked++;
            }
        }
        for (String hit : Discovery.methodsUsing("insert called,but not response for position:")) {
            for (Method method : own(panel, hit)) {
                Class<?>[] p = method.getParameterTypes();
                if (p.length != 2 || p[0] != int.class || p[1] != List.class) continue;
                Hooks.hook(method, new Hooks.Hook() {
                    @Override protected void before(Hooks.Call param) {
                        if (!(param.args[1] instanceof List<?>)) return;
                        List<?> filtered = filterInsertion((List<?>) param.args[1], param.thisObject);
                        if (filtered == param.args[1]) return;
                        if (filtered.isEmpty()) param.setResult(null);
                        else param.args[1] = filtered;
                    }
                });
                hooked++;
            }
        }
        RuntimeLog.log("feed insertions: " + hooked + " hook(s)");
    }

    private static List<Method> own(Class<?> type, String hit) {
        List<Method> found = new ArrayList<>();
        String[] parts = hit.split("#", 2);
        if (parts.length != 2 || !parts[0].equals(type.getName())) return found;
        for (Method method : Reflect.methods(type)) if (method.getName().equals(parts[1])) found.add(method);
        return found;
    }

    private static boolean isSuggestedAcquaintance(Object aweme) {
        if (aweme == null) return false;
        if (isFriendCard(aweme)) return true;
        Object relation = Reflect.call(aweme, "getRelationRecommendInfo");
        if (relation == null) relation = Reflect.get(aweme, "relationRecommendInfo");
        if (relation != null) {
            boolean familiar = Reflect.callBoolean(aweme, "isFamiliar") || Reflect.getBoolean(aweme, "isFamiliar");
            if (FeedSuggestionClassifier.shouldRemove(familiar, true, hasMarker(relation))) return true;
        }
        Object label = Reflect.call(aweme, "getRelationLabel");
        if (label == null) label = Reflect.get(aweme, "relationLabel");
        if (hasMarker(label)) return true;
        Object feedLabel = Reflect.call(aweme, "getFeedRelationLabel");
        if (feedLabel == null) feedLabel = Reflect.get(aweme, "feedRelationLabel");
        return hasMarker(feedLabel);
    }

    private static boolean hasMarker(Object model) {
        if (model == null) return false;
        for (String name : SUGGESTION_METHODS) {
            if (FeedSuggestionClassifier.hasAcquaintanceMarker(Reflect.call(model, name))) return true;
        }
        for (String name : SUGGESTION_FIELDS) {
            if (FeedSuggestionClassifier.hasAcquaintanceMarker(Reflect.get(model, name))) return true;
        }
        return false;
    }
}
