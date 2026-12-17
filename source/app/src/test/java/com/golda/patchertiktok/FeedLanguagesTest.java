package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static com.golda.patchertiktok.FeedLanguages.Match.*;

/** Local stand-ins mirror the original-caption fields, not the current translation tracks. */
public class FeedLanguagesTest {
    private final String raw = Prefs.text(Prefs.FEED_LANGUAGES);
    private final String countries = Prefs.text(Prefs.FILTER_COUNTRIES);
    private final String words = Prefs.text(Prefs.FILTER_WORDS);
    private final String region = Prefs.region();
    private final Locale locale = I18n.locale();
    private final String[] flags = {Prefs.FILTER_LANGUAGE, Prefs.CUSTOM_FILTER,
            Prefs.HIDE_SEEN, Prefs.OLD_VIDEOS, Prefs.REGION_LANGUAGE, Prefs.ADS, Prefs.LIVE,
            Prefs.ACQUAINTANCES, Prefs.AI_CONTENT, Prefs.PROMO, Prefs.HIDE_PHOTOS};
    private final boolean[] saved = new boolean[flags.length];
    private final FeedLanguages preferred = FeedLanguages.forSelection("uk,fr,pt-BR", "de");
    private final FeedCountryTest.Panel forYou = new FeedCountryTest.Panel("homepage_hot");

    @Before public void setup() {
        for (int i = 0; i < flags.length; i++) {
            saved[i] = Prefs.on(flags[i]);
            Prefs.set(flags[i], false);
        }
        Prefs.set(Prefs.FILTER_LANGUAGE, true);
        Prefs.setText(Prefs.FEED_LANGUAGES, "uk,fr,pt");
        Prefs.setText(Prefs.FILTER_WORDS, "");
        Prefs.setText(Prefs.FILTER_COUNTRIES, "");
        Prefs.setRegion("de");
    }
    @After public void restore() {
        Prefs.setText(Prefs.FEED_LANGUAGES, raw);
        Prefs.setText(Prefs.FILTER_COUNTRIES, countries);
        Prefs.setText(Prefs.FILTER_WORDS, words);
        Prefs.setRegion(region);
        for (int i = 0; i < flags.length; i++) Prefs.set(flags[i], saved[i]);
        I18n.use(locale);
    }

    static final class Track {
        String languageCode;
        boolean isOriginalCaption, isRealtimeTranslated;
        Track(String language, boolean original) {
            languageCode = language;
            isOriginalCaption = original;
        }
    }
    static final class Captions {
        Track originalCaptionLanguage;
        List<Track> captionList = new ArrayList<>();
    }
    static final class Video {
        final Captions captionModel = new Captions();
        public Captions getCaptionModel() { return captionModel; }
    }
    static final class Post {
        String region = "DE", descLanguage, photoTitleLanguageCode, textStickerMajorityLang;
        String desc = "just a caption";
        Video original = new Video(), translated;
        boolean isPlayingTranslatedVideo;
        int reads, countryReads, textReads;
        long time = 10;
        Post(String spoken, String description) {
            if (spoken != null) original.captionModel.originalCaptionLanguage = new Track(spoken, true);
            descLanguage = description;
        }
        public Video getOriginalVideo() { reads++; return original; }
        public Video getVideo() { reads++; return translated; }
        public String getRegion() { countryReads++; return region; }
        public Post getAuthor() { countryReads++; return this; }
        public String getLanguage() { throw new AssertionError("an account is not a language signal"); }
        public String getDesc() { textReads++; return desc; }
        public long getCreateTime() { return time; }
    }

    @Test public void actualLanguageOverridesAnyCombinationOfGermanyFlags() {
        Prefs.setText(Prefs.FEED_LANGUAGES, "ru,en");
        Post russian = new Post("ru-RU", "de"), american = new Post("EN_us", "de");
        Post german = new Post("de", "ru"), unknown = new Post(null, null);
        german.region = "RU";
        List<Post> page = Arrays.asList(russian, german, american, unknown);
        List<Post> expected = Arrays.asList(russian, american, unknown);
        for (String country : new String[]{"de", "en", "us", "fr", ""}) {
            Prefs.setRegion(country);
            assertEquals(expected, FeedFilter.filter(page, true, true));
            assertEquals(expected, FeedFilter.filterPanelPreferences(page, forYou));
            assertEquals(expected, FeedFilter.filterInsertion(page, forYou));
        }
        assertEquals(0, russian.countryReads + american.countryReads + german.countryReads + unknown.countryReads);
        assertEquals(0, russian.textReads + american.textReads + german.textReads);
        assertEquals(4, page.size());
    }

    @Test public void multipleLanguagesAndOriginalTracksWinOverDubAndTranslatedSubtitles() {
        Post first = new Post("fra", "it");
        assertEquals(ALLOWED, preferred.match(first));
        Post mixed = new Post("de", "en");
        mixed.original.captionModel.captionList.add(new Track("uk", false));
        Track translated = new Track("fr", true);
        translated.isRealtimeTranslated = true;
        mixed.original.captionModel.captionList.add(translated);
        mixed.isPlayingTranslatedVideo = true;
        mixed.translated = new Post("pt", "fr").original;
        assertEquals(OTHER, preferred.match(mixed));
        mixed.original.captionModel.captionList.add(new Track("pt_PT", true));
        assertEquals(ALLOWED, preferred.match(mixed));
        mixed.original = null;
        assertEquals(OTHER, preferred.match(mixed));
        mixed.isPlayingTranslatedVideo = false;
        assertEquals(ALLOWED, preferred.match(mixed));
    }

    @Test public void acceptsAnyChosenOriginalTextAndFallsBackToDescriptionLast() {
        Post post = new Post(null, "de");
        assertEquals(OTHER, preferred.match(post));
        post.textStickerMajorityLang = "UK";
        assertEquals(ALLOWED, preferred.match(post));
        post.textStickerMajorityLang = "ja";
        post.photoTitleLanguageCode = "fr-CA";
        assertEquals(ALLOWED, preferred.match(post));
        post.photoTitleLanguageCode = "zxx";
        post.descLanguage = "uk";
        assertEquals(OTHER, preferred.match(post));
        post.textStickerMajorityLang = "und";
        assertEquals(ALLOWED, preferred.match(post));
        post.original.captionModel.originalCaptionLanguage = new Track("es", true);
        post.textStickerMajorityLang = "pt";
        assertEquals(ALLOWED, preferred.match(post));
    }

    @Test public void noLanguageGuessFromLocationAccountTagsOrTranslatedTracks() {
        for (String unknown : new String[]{null, "", " ", "und", "zxx", "un", "mul", "XX", "12", "??", "not-a-language"}) {
            Post post = new Post(unknown, unknown);
            post.original.captionModel.captionList.add(new Track("de", false));
            assertEquals(unknown, UNKNOWN, preferred.match(post));
        }
        for (String tags : new String[]{"", "#fyp #de", "🇩🇪 @name  #TikTok", "https://example.org/a", "🤍🎵！", "＃trend ＠name"}) {
            Post post = new Post(null, "de");
            post.desc = tags;
            assertEquals(tags, UNKNOWN, preferred.match(post));
        }
        assertTrue(FeedLanguages.hasWords("#fun vraiment bien"));
        assertTrue(FeedLanguages.hasWords("谢谢"));
        assertEquals(UNKNOWN, preferred.match(null));
    }

    @Test public void descriptionLanguageWithoutAnActualDescriptionIsNotEvidence() {
        Post missing = new Post(null, "de");
        missing.desc = null;
        assertEquals(UNKNOWN, preferred.match(missing));
        assertEquals(UNKNOWN, preferred.match(new Object() {
            public String getDescLanguage() { return "de"; }
        }));
        List<Post> page = Collections.singletonList(missing);
        assertSame(page, FeedFilter.filter(page, true, true));
        assertSame(page, FeedFilter.filterPanelPreferences(page, forYou));
        missing.desc = "Guten Morgen";
        assertEquals(OTHER, preferred.match(missing));
    }

    @Test public void automaticFollowsTheActualTikTokLocaleNotTheTranslationOrSim() {
        Prefs.setText(Prefs.FEED_LANGUAGES, "");
        for (String code : new String[]{"ru", "uk", "fr", "ar", "be", "kk", "ja", "pt", "zh", "id"}) {
            I18n.use(Locale.forLanguageTag(code));
            assertEquals(code, FeedLanguages.active().csv);
            assertEquals(code, Recommendation.preference(I18n.locale().getLanguage()).csv);
        }
        I18n.use(Locale.GERMAN);
        Prefs.setText(Prefs.FEED_LANGUAGES, "ja,pt-BR,UK,pt_PT");
        assertEquals("ja,pt,uk", FeedLanguages.active().csv);
        assertEquals("ja,pt,uk", Recommendation.preference("de").csv);
        List<String> host = Recommendation.preference("fr").requestList();
        assertEquals(Arrays.asList("ja", "pt", "uk"), host);
        host.clear();
        assertEquals(3, Recommendation.preference("fr").requestList().size());
        Prefs.set(Prefs.FILTER_LANGUAGE, false);
        assertNull(FeedLanguages.active());
        assertEquals("de", Recommendation.preference("de").csv);
        assertEquals("ja,pt,uk", Prefs.text(Prefs.FEED_LANGUAGES));
    }

    @Test public void languageAliasesAreDeduplicatedAndInvalidListsCannotHideEverything() {
        assertEquals("id,he,yi,ru", FeedLanguages.normalize("in, id, iw,he, ji,yi, rus, RU-ru"));
        assertEquals("", FeedLanguages.normalize("  "));
        for (String raw : new String[]{null, "ru,,fr", "en,null", "en,", "bad!", "und", "ru,zz", "x".repeat(4097)})
            assertNull(raw, FeedLanguages.normalize(raw));
        assertEquals(UNKNOWN, FeedLanguages.forSelection("", "und").match(new Post("ru", "en")));
    }

    @Test public void otherScreensAndDisabledFilterDoNotReadLanguageOrCountry() {
        Post post = new Post("ja", "de");
        List<Post> page = Collections.singletonList(post);
        for (String name : new String[]{"homepage_follow", "homepage_friends", "personal_homepage",
                "others_homepage", "search_result", null, ""}) {
            FeedCountryTest.Panel panel = new FeedCountryTest.Panel(name);
            assertSame(page, FeedFilter.filterInsertion(page, panel));
            assertSame(page, FeedFilter.filterPanelPreferences(page, panel));
        }
        assertSame(page, FeedFilter.filter(page, false, true));
        Prefs.set(Prefs.FILTER_LANGUAGE, false);
        assertSame(page, FeedFilter.filter(page, true));
        assertSame(page, FeedFilter.filterPanelPreferences(page, forYou));
        assertEquals(0, post.reads + post.textReads + post.countryReads);
    }

    @Test public void lateMetadataAndNewSelectionsAreRespectedWithoutMutatingTheHostList() {
        Post post = new Post(null, null);
        class Wrapper { final Post mAweme = post; }
        List<?> page = Collections.singletonList(new Wrapper());
        assertSame(page, FeedFilter.filter(page, true));
        FeedFilter.Snapshot snapshot = new FeedFilter.Snapshot(page, true, Prefs.revision());
        post.descLanguage = "pl-PL";
        assertTrue(FeedFilter.filterPanelPreferences(page, forYou).isEmpty());
        Prefs.setText(Prefs.FEED_LANGUAGES, "uk,pl");
        assertFalse(snapshot.matches(page, true, Prefs.revision()));
        assertSame(page, FeedFilter.filterPanelPreferences(page, forYou));
        assertEquals(1, page.size());
    }

    @Test public void explicitCountriesStillBlockAndEmptyFallbackCannotResurrectForeignPosts() {
        Prefs.set(Prefs.CUSTOM_FILTER, true);
        Prefs.setText(Prefs.FILTER_COUNTRIES, "de");
        Prefs.setText(Prefs.FILTER_WORDS, "caption");
        Post block = new Post("fr", "ja"), foreign = new Post("ja", "fr"), soft = new Post("pt", "es");
        soft.region = foreign.region = "US";
        block.time = 60;
        foreign.time = 90;
        assertTrue(FeedFilter.filter(Arrays.asList(block, foreign), true, true).isEmpty());
        assertEquals(Collections.singletonList(soft), FeedFilter.filter(Arrays.asList(foreign, soft, block), true, true));
        assertTrue(FeedFilter.filterPanelPreferences(Arrays.asList(foreign, block), forYou).isEmpty());
    }

    @Test public void mixedForeignAndAllowedPostsKeepOrderAcrossAllRecommendationRoutes() {
        String[] codes = {null, "und", "en", "pt", "pt-BR", "uk", "fr", "fr_CA", "de", "zh"};
        Random random = new Random(85);
        for (int batch = 0; batch < 350; batch++) {
            List<Post> page = new ArrayList<>(), expected = new ArrayList<>();
            for (int i = random.nextInt(19); i > 0; i--) {
                int index = random.nextInt(codes.length);
                Post post = new Post(codes[index], null);
                page.add(post);
                if (index <= 1 || index >= 3 && index <= 7) expected.add(post);
            }
            assertEquals(expected, FeedFilter.filter(page, true, true));
            assertEquals(expected, FeedFilter.filterInsertion(page, forYou));
            assertEquals(expected, FeedFilter.filterPanelPreferences(page, forYou));
        }
    }
}
