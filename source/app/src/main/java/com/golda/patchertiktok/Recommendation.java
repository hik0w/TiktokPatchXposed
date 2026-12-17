package com.golda.patchertiktok;

import android.app.Application;
import android.content.res.Resources;

/** TikTok 48.2.4 uses both a comma-separated content preference and a list of language codes. */
final class Recommendation {
    private static volatile Application app;

    private Recommendation() { }

    static String language() {
        Application context = app;
        Resources resources = context != null ? context.getResources() : Resources.getSystem();
        String language = resources.getConfiguration().getLocales().get(0).getLanguage();
        if (language.isEmpty()) language = Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage();
        return language.isEmpty() ? "en" : language;
    }

    static FeedLanguages preference(String appLanguage) {
        String choices = Prefs.on(Prefs.FILTER_LANGUAGE) ? Prefs.text(Prefs.FEED_LANGUAGES) : "";
        return FeedLanguages.forSelection(choices, appLanguage);
    }

    static void install(Application context, ClassLoader loader) {
        app = context;
        Hooks.Replace language = new Hooks.Replace() {
            @Override protected Object replace(Hooks.Call param) {
                FeedLanguages selected = preference(language());
                return selected.csv.isEmpty() ? language() : selected.csv;
            }
        };
        Class<?> service = Hooks.findClass(
                "com.ss.android.ugc.aweme.contentlanguage.ContentLanguageServiceImpl", loader);
        if (service != null) {
            try {
                Hooks.findAndHook(service, "getContentLanguage", language);
                Hooks.findAndHook(service, "getLanguage", new Hooks.Replace() {
                    @Override protected Object replace(Hooks.Call param) {
                        return preference(language()).requestList();
                    }
                });
            } catch (Throwable error) {
                RuntimeLog.log("content language unavailable: " + error.getClass().getSimpleName());
            }
        }
        Class<?> guide = Hooks.findClass(
                "com.ss.android.ugc.aweme.contentlanguage.api.ContentLanguageGuideServiceImpl", loader);
        if (guide != null) {
            try {
                Hooks.findAndHook(guide, "getContentLanguage", language);
            } catch (Throwable ignored) { }
        }
    }
}
