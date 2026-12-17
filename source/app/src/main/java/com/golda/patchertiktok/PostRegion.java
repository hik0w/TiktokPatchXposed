package com.golda.patchertiktok;

/** The post and its creator may have different regions. Never infer either from the viewer,
 * the caption language, a tagged place, or a list of countries where the post can be shown. */
final class PostRegion {
    private static final String[] GETTERS = {"getRegion", "getAccountRegion", "getIsoCountryCode", "getCountry"};
    private static final String[] FIELDS = {"region", "accountRegion", "isoCountryCode", "country"};

    private PostRegion() { }

    static Object author(Object post) {
        Object author = Reflect.call(post, "getAuthor");
        return author != null ? author : Reflect.get(post, "author");
    }

    static String creator(Object user) {
        if (user == null) return null;
        for (int i = 0; i < GETTERS.length; i++) {
            String value = code(Reflect.call(user, GETTERS[i]));
            if (value == null) value = code(Reflect.get(user, FIELDS[i]));
            if (value != null) return value;
        }
        return null;
    }

    static String video(Object post) {
        String value = code(Reflect.call(post, "getRegion"));
        return value != null ? value : code(Reflect.get(post, "region"));
    }

    private static String code(Object value) {
        if (!(value instanceof String)) return null;
        String code = ((String) value).trim();
        if (!RegionFlag.valid(code) || "ZZ".equalsIgnoreCase(code) || "XX".equalsIgnoreCase(code)
                || "UN".equalsIgnoreCase(code)) return null;
        return code;
    }

    /** Only the explicit country blocklist uses location. */
    static boolean blocked(Object post, Object author, FilterRules rules) {
        return rules.hidesCountry(creator(author)) || rules.hidesCountry(video(post));
    }
}
