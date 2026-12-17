package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Random;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Model data only. No account, traffic, system locale or clock is needed. */
public class FeedCountryTest {
    private static final String[] FLAGS = {Prefs.ADS, Prefs.LIVE, Prefs.ACQUAINTANCES, Prefs.PROMO,
            Prefs.AI_CONTENT, Prefs.HIDE_PHOTOS, Prefs.OLD_VIDEOS, Prefs.CUSTOM_FILTER,
            Prefs.HIDE_SEEN, Prefs.FILTER_LANGUAGE, Prefs.FEED_REGION_OWN, Prefs.REGION_LANGUAGE};
    private final boolean[] saved = new boolean[FLAGS.length];
    private final String region = Prefs.region();
    private final String feed = Prefs.text(Prefs.FEED_REGION);
    private final String countries = Prefs.text(Prefs.FILTER_COUNTRIES);
    private final String words = Prefs.text(Prefs.FILTER_WORDS);

    @Before public void init() {
        for (int i = 0; i < FLAGS.length; i++) {
            saved[i] = Prefs.on(FLAGS[i]);
            Prefs.set(FLAGS[i], false);
        }
        Prefs.setRegion(" DE ");
        Prefs.setText(Prefs.FILTER_COUNTRIES, "de");
        Prefs.setText(Prefs.FILTER_WORDS, "");
        Prefs.set(Prefs.CUSTOM_FILTER, true);
    }

    @After public void restore() {
        Prefs.setRegion(region);
        Prefs.setText(Prefs.FEED_REGION, feed);
        Prefs.setText(Prefs.FILTER_COUNTRIES, countries);
        Prefs.setText(Prefs.FILTER_WORDS, words);
        for (int i = 0; i < FLAGS.length; i++) Prefs.set(FLAGS[i], saved[i]);
    }

    static final class Creator {
        String region, accountRegion, isoCountryCode, country;
        Creator(String code) { region = code; }
        public String getRegion() { return region; }
        public String getAccountRegion() { return accountRegion; }
    }
    static final class Post {
        final Creator author;
        String region;
        int reads, dates;
        long time = 10;
        Post(String creator, String post) {
            author = creator == null ? null : new Creator(creator);
            region = post;
        }
        public Creator getAuthor() { reads++; return author; }
        public String getRegion() { reads++; return region; }
        public long getCreateTime() { dates++; return time; }
        public String getDesc() { return "travel"; }
        public String getAid() { return "123456"; }
    }
    static final class Panel {
        final String event;
        int reads;
        Panel(String value) { event = value; }
        public String getEventType() { reads++; return event; }
    }
    private final Panel fyp = new Panel("homepage_hot");

    @Test public void manualCountryListStillMatchesEitherCountry() {
        Post creator = new Post("dE", "fr"), video = new Post("us", " DE ");
        Post both = new Post("de", "de"), allowed = new Post("us", "fr");
        List<?> page = Arrays.asList(creator, video, allowed, both);
        assertEquals(Collections.singletonList(allowed), FeedFilter.filter(page, true, true));
        assertEquals(1, creator.reads);
        assertEquals(2, video.reads);
        assertEquals(0, creator.dates + video.dates + both.dates);
        assertEquals(4, page.size());
        assertEquals(Collections.singletonList(allowed), FeedFilter.filterPanelPreferences(page, fyp));
        assertEquals(Collections.singletonList(allowed), FeedFilter.filterInsertion(page, fyp));
    }

    @Test public void simAndFeedCountriesNeverSilentlyBecomeABlocklist() {
        Prefs.set(Prefs.FEED_REGION_OWN, true);
        Prefs.setText(Prefs.FEED_REGION, "fr");
        Prefs.set(Prefs.REGION_LANGUAGE, true);
        Prefs.set(Prefs.CUSTOM_FILTER, false);
        Prefs.set(Prefs.FILTER_LANGUAGE, true);
        Post first = new Post("FR", "fr"), second = new Post("FR", "de"), third = new Post("DE", "de");
        List<?> page = Arrays.asList(first, second, third);
        for (String country : new String[]{"de", "fr", "us", ""}) {
            Prefs.setRegion(country);
            assertSame(page, FeedFilter.filter(page, true));
            assertSame(page, FeedFilter.filterPanelPreferences(page, fyp));
            assertSame(page, FeedFilter.filterInsertion(page, fyp));
        }
        assertEquals(0, first.reads + second.reads + third.reads);
    }

    @Test public void noCountryLookupsOnOtherScreensOrWhenSwitchedOff() {
        Post post = new Post("de", "de");
        List<?> page = Collections.singletonList(post);
        Prefs.set(Prefs.CUSTOM_FILTER, true);
        Prefs.setText(Prefs.FILTER_COUNTRIES, "de");
        assertSame(page, FeedFilter.filter(page, false, true));
        for (String event : new String[]{null, "", "homepage_follow", "homepage_friends", "personal_homepage",
                "others_homepage", "search_result", "homepage_hot_topic", "notification_page"}) {
            Panel other = new Panel(event);
            assertSame(page, FeedFilter.filterPanelPreferences(page, other));
            assertSame(page, FeedFilter.filterInsertion(page, other));
        }
        assertFalse(FeedFilter.forYouPanel(null));
        Prefs.set(Prefs.CUSTOM_FILTER, false);
        Prefs.set(Prefs.FILTER_LANGUAGE, false);
        assertSame(page, FeedFilter.filterPanelPreferences(page, fyp));
        assertSame(page, FeedFilter.filter(page, true, true));
        assertEquals(0, post.reads);
        assertEquals(0, fyp.reads);
    }

    @Test public void missingMetadataIsNotGuessedAndPlaceholderCodesAllowAccountFallbacks() {
        Post unknown = new Post("XX", " ZZ "), language = new Post("de-DE", "DEU");
        Post second = new Post("UN", null), iso = new Post(" ", null), last = new Post("12", null);
        second.author.accountRegion = "de";
        iso.author.isoCountryCode = " DE ";
        last.author.country = "DE";
        class EmptyMetadata {
            public String getDescLanguage() { return "de"; }
            public List<String> getGeofencingRegions() { return Collections.singletonList("DE"); }
        }
        Object noRegion = new EmptyMetadata();
        List<?> page = Arrays.asList(unknown, language, second, iso, noRegion, last);
        assertEquals(Arrays.asList(unknown, language, noRegion), FeedFilter.filter(page, true));
        assertNull(PostRegion.creator(null));
        assertNull(PostRegion.video(null));
    }

    @Test public void everyWrapperAndRawFieldsAreHandledWithoutMutatingTheHostList() {
        class RawPost { final Creator author = new Creator("DE"); }
        class RawVideo { final String region = "de"; }
        class A { final Object mAweme = new RawPost(); }
        class B { final Object aweme = new RawVideo(); }
        class C { final Object item = new Post(null, "de"); }
        List<?> page = Collections.unmodifiableList(Arrays.asList(new A(), new B(), new C()));
        for (int i = 0; i < 10; i++) {
            assertTrue(FeedFilter.filter(page, true, true).isEmpty());
            assertTrue(FeedFilter.filterPanelPreferences(page, fyp).isEmpty());
            assertTrue(FeedFilter.filterInsertion(page, fyp).isEmpty());
        }
        assertEquals(3, page.size());
    }

    @Test public void strictExclusionWinsOverAgeWordsAndTheEmptyPageFallback() {
        Prefs.set(Prefs.OLD_VIDEOS, true);
        Prefs.set(Prefs.HIDE_SEEN, true);
        Prefs.set(Prefs.CUSTOM_FILTER, true);
        Prefs.setText(Prefs.FILTER_WORDS, "travel");
        Prefs.setText(Prefs.FILTER_COUNTRIES, "de,FR");
        Post sim = new Post("de", "it"), country = new Post("it", "fr");
        Post first = new Post("us", "us"), second = new Post(null, "jp");
        sim.time = 90;
        country.time = 100;
        second.time = 25;
        assertTrue(FeedFilter.filter(Arrays.asList(sim, country), true, true).isEmpty());
        assertEquals(Collections.singletonList(second),
                FeedFilter.filter(Arrays.asList(sim, first, country, second), true, true));
        assertEquals(0, sim.dates + country.dates);
        Prefs.setText(Prefs.FILTER_COUNTRIES, "fr");
        assertTrue(FeedFilter.filter(Collections.singletonList(country), true).isEmpty());
        assertEquals(Collections.singletonList(sim), FeedFilter.filter(Arrays.asList(sim, country), true));
        Prefs.set(Prefs.CUSTOM_FILTER, false);
        assertEquals(Collections.singletonList(country), FeedFilter.filter(Arrays.asList(sim, country), true));
    }

    @Test public void sameSizeReplacementsAndPreferenceChangesInvalidateSnapshotsWithoutReadingModels() {
        for (List<Post> list : Arrays.asList(new ArrayList<Post>(), new LinkedList<Post>())) {
            Post old = new Post(null, null);
            list.add(old);
            FeedFilter.Snapshot snapshot = new FeedFilter.Snapshot(list, true, Prefs.revision());
            assertTrue(snapshot.matches(list, true, Prefs.revision()));
            assertFalse(snapshot.matches(list, false, Prefs.revision()));
            assertFalse(snapshot.matches(new ArrayList<>(list), true, Prefs.revision()));
            assertEquals(0, old.reads);
            list.set(0, new Post("de", "fr"));
            assertFalse(snapshot.matches(list, true, Prefs.revision()));
            list.set(0, old);
            old.region = "de";
            assertTrue(FeedFilter.filterPanelPreferences(list, fyp).isEmpty());
            Prefs.set(Prefs.CUSTOM_FILTER, false);
            assertFalse(snapshot.matches(list, true, Prefs.revision()));
            assertSame(list, FeedFilter.filterPanelPreferences(list, fyp));
            Prefs.set(Prefs.CUSTOM_FILTER, true);
        }
    }

    @Test public void mixedBatchesKeepOnlyAllowedPostsInOrderAcrossAllForYouRoutes() {
        Prefs.set(Prefs.CUSTOM_FILTER, true);
        Prefs.setText(Prefs.FILTER_COUNTRIES, "jp,FR,de");
        Random random = new Random(7729);
        String[] codes = {null, "FR", "jp", "DE", "gb", "us", "zz", ""};
        List<String> blocked = Arrays.asList("FR", "jp", "DE");
        for (int i = 0; i < 500; i++) {
            List<Post> page = new ArrayList<>(), expected = new ArrayList<>();
            int length = random.nextInt(35);
            for (int j = 0; j < length; j++) {
                String author = codes[random.nextInt(codes.length)];
                String video = codes[random.nextInt(codes.length)];
                Post post = new Post(author, video);
                page.add(post);
                if (!blocked.contains(author) && !blocked.contains(video)) expected.add(post);
            }
            assertEquals(expected, FeedFilter.filter(page, true, true));
            assertEquals(expected, FeedFilter.filterInsertion(page, fyp));
            assertEquals(expected, FeedFilter.filterPanelPreferences(page, fyp));
            assertSame(page, FeedFilter.filter(page, false, true));
        }
    }
}
