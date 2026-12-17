package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FeedFilterReadsTest {
    private static final String[] FLAGS = {Prefs.ADS, Prefs.LIVE, Prefs.ACQUAINTANCES, Prefs.PROMO,
            Prefs.AI_CONTENT, Prefs.HIDE_PHOTOS, Prefs.OLD_VIDEOS, Prefs.CUSTOM_FILTER, Prefs.HIDE_SEEN};
    private final boolean[] saved = new boolean[FLAGS.length];

    @Before public void init() {
        for (int i = 0; i < FLAGS.length; i++) {
            saved[i] = Prefs.on(FLAGS[i]);
            Prefs.set(FLAGS[i], false);
        }
    }

    @After public void restore() {
        for (int i = 0; i < FLAGS.length; i++) Prefs.set(FLAGS[i], saved[i]);
    }

    static final class Post {
        int adReads, liveReads, dateReads, familiarReads;
        boolean ad, live, photo;
        long time;
        Post(long time) { this.time = time; }
        public boolean isAd() { adReads++; return ad; }
        public boolean isLive() { liveReads++; return live; }
        public boolean isFamiliar() { familiarReads++; return false; }
        public long getCreateTime() { dateReads++; return time; }
        public Object getPhotoModeImageInfo() { return photo ? this : null; }
        public List<?> getImageList() { return Collections.singletonList(1); }
    }

    static final class Wrapper {
        final Object mAweme;
        final boolean isAd;
        Wrapper(Object post, boolean ad) { mAweme = post; isAd = ad; }
    }

    @Test public void ordinaryPostIsCheckedJustOnceAndSkipsUnusedDateAndRelation() {
        Post post = new Post(10);
        List<?> items = Collections.singletonList(post);
        assertSame(items, FeedFilter.filter(items, true, true));
        assertEquals(0, post.liveReads + post.adReads + post.dateReads + post.familiarReads);
        Prefs.set(Prefs.ADS, true);
        Prefs.set(Prefs.LIVE, true);
        Prefs.set(Prefs.ACQUAINTANCES, true);
        assertSame(items, FeedFilter.filter(items, true, true));
        assertEquals(1, post.liveReads);
        assertEquals(1, post.adReads);
        assertEquals(0, post.dateReads + post.familiarReads);
    }

    @Test public void bothWrapperAndInnerPostStillParticipate() {
        Prefs.set(Prefs.ADS, true);
        Prefs.set(Prefs.LIVE, true);
        Post first = new Post(10), second = new Post(20), third = new Post(30);
        first.ad = true;
        second.live = true;
        Wrapper keep = new Wrapper(third, false);
        List<?> items = Arrays.asList(new Wrapper(first, false), new Wrapper(second, false),
                new Wrapper(third, true), keep);
        assertEquals(Collections.singletonList(keep), FeedFilter.filter(items, true, true));
        assertEquals(0, first.dateReads + second.dateReads + third.dateReads);
        assertEquals(4, items.size());
    }

    @Test public void laterRejectionsNeedNoDateOnceAnItemWasKept() {
        Post kept = new Post(20), album = new Post(30);
        album.photo = true;
        Prefs.set(Prefs.HIDE_PHOTOS, true);
        assertEquals(Collections.singletonList(kept), FeedFilter.filter(Arrays.asList(kept, album), true));
        assertEquals(0, kept.dateReads + album.dateReads);
        Prefs.set(Prefs.OLD_VIDEOS, true);
        assertEquals(Collections.singletonList(album), FeedFilter.filter(Arrays.asList(kept, album), true));
        assertEquals(1, kept.dateReads);
        assertEquals(1, album.dateReads);
    }

    @Test public void fallbackNeverRestoresAnAdOrLiveRoom() {
        Post ad = new Post(90), live = new Post(80), first = new Post(10), last = new Post(45);
        ad.ad = true;
        live.live = true;
        first.photo = last.photo = true;
        Prefs.set(Prefs.ADS, true);
        Prefs.set(Prefs.LIVE, true);
        Prefs.set(Prefs.HIDE_PHOTOS, true);
        assertEquals(Collections.singletonList(last), FeedFilter.filter(Arrays.asList(ad, first, live, last), true));
        assertTrue(FeedFilter.filter(Arrays.asList(ad, live), true).isEmpty());
        assertEquals(0, ad.dateReads + live.dateReads);
    }
}
