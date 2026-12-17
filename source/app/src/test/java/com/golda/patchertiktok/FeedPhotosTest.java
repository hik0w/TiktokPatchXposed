package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Test;

public class FeedPhotosTest {
    static final class Photos {
        final List<?> images;
        Photos(List<?> images) { this.images = images; }
        public List<?> getImageList() { return images; }
    }

    static final class Post {
        final long time;
        final Photos photos;
        Post(long time, Photos photos) { this.time = time; this.photos = photos; }
        public long getCreateTime() { return time; }
        public Photos getPhotoModeImageInfo() { return photos; }
    }

    static final class Wrapper {
        final Post aweme;
        Wrapper(Post value) { aweme = value; }
    }

    private final Post album = new Post(20, new Photos(Arrays.asList("1", "2")));
    private final Post video = new Post(10, null);
    private final Post empty = new Post(30, new Photos(Collections.emptyList()));

    @After public void restoreDefaults() { Prefs.set(Prefs.HIDE_PHOTOS, false); }

    @Test public void disabledByDefaultAndConfinedToRecommendations() {
        List<?> posts = Arrays.asList(album, video);
        assertFalse(Prefs.on(Prefs.HIDE_PHOTOS));
        assertSame(posts, FeedFilter.filter(posts, true, true));
        Prefs.set(Prefs.HIDE_PHOTOS, true);
        assertSame(posts, FeedFilter.filter(posts, false, true));
        assertSame(posts, FeedFilter.filter(posts));
        assertEquals(Collections.singletonList(video), FeedFilter.filter(posts, true, true));
        assertEquals(2, posts.size());
    }

    @Test public void keepsUnknownAndEmptyPhotoMetadata() {
        Prefs.set(Prefs.HIDE_PHOTOS, true);
        Object other = new Object();
        List<?> posts = Arrays.asList(new Wrapper(album), video, empty, other);
        assertEquals(Arrays.asList(video, empty, other), FeedFilter.filter(posts, true));
        assertFalse(FeedFilter.isPhotoPost(null));
    }

    @Test public void retainsNewestItemWhenEveryPostOnThePageIsAnAlbum() {
        Prefs.set(Prefs.HIDE_PHOTOS, true);
        Post latest = new Post(40, new Photos(Collections.singletonList("image")));
        assertEquals(Collections.singletonList(latest), FeedFilter.filter(Arrays.asList(album, latest), true));
    }
}
