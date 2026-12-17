package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

public class SeenVideosTest {
    @Test public void disabledHistoryDoesNotAllocateAnIndexOrReadVideoIds() throws Exception {
        class Post {
            int reads;
            public String getAid() { reads++; return "123"; }
        }
        Post post = new Post();
        assertEquals(0, SeenVideos.size());
        for (int i = 0; i < 100; i++) assertFalse(SeenVideos.seen(post));
        assertEquals(0, post.reads);
        java.lang.reflect.Field history = SeenVideos.class.getDeclaredField("history");
        history.setAccessible(true);
        assertNull(history.get(null));
    }

    @Test public void watchedThresholdsIncludeShortUnknownAndLongPosts() {
        for (long[] point : new long[][]{{-1, 2000}, {0, 2000}, {600, 300}, {1000, 1000},
                {9000, 1000}, {21000, 2100}, {50000, 5000}, {250000, 5000}}) {
            assertFalse(SeenVideos.watched(point[1] - 1, point[0]));
            assertTrue(SeenVideos.watched(point[1], point[0]));
        }
    }
}
