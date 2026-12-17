package com.golda.patchertiktok;

import static org.junit.Assert.*;

import com.golda.patchertiktok.I18n.S;
import org.junit.Test;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class VideoInfoTest {
    static final class Post {
        int statsReads;
        String id = "post";
        String statsId = "post";
        String region = "JP";
        boolean carousel;
        long created = 1_715_000_000L;
        public String getAid() { return id; }
        public String getRegion() { return region; }
        public long getCreateTime() { return created; }
        public Object getAuthor() { return new Object() { public String getRegion() { return "de"; } }; }
        public Object getVideo() {
            return new Object() {
                public int getHeight() { return 1920; }
                public int getWidth() { return 1080; }
                public int getDuration() { return 125_200; }
            };
        }
        public List<?> getImageInfos() { return carousel ? Collections.singletonList("photo") : null; }
        public Object getStatistics() {
            statsReads++;
            return new Object() {
                public String getAid() { return statsId; }
                public long getDiggCount() { return 65372; }
                public long getPlayCount() { return 4_294_967_296L; }
                public long getCommentCount() { return 752; }
                public long getShareCount() { return 3091; }
                public long getCollectCount() { return 853; }
            };
        }
    }

    private static List<VideoInfo.Fact> read(Object post) {
        return VideoInfo.read(post, Locale.US, 1_800_000_000_000L);
    }

    private static VideoInfo.Fact find(List<VideoInfo.Fact> facts, S key) {
        for (VideoInfo.Fact fact : facts) if (fact.name == key) return fact;
        return null;
    }

    @Test public void metadataAndCountsKeepTheirOwnSourceAndFullPrecision() {
        Post post = new Post();
        List<VideoInfo.Fact> facts = read(post);
        assertEquals(10, facts.size());
        assertEquals(1, post.statsReads);
        assertTrue(find(facts, S.VIDEO_PUBLISHED).value.contains("2024"));
        assertEquals("2:05", find(facts, S.VIDEO_DURATION).value);
        assertEquals("1080 × 1920", find(facts, S.VIDEO_RESOLUTION).value);
        assertEquals("Japan", find(facts, S.RI_VIDEO_REGION).value);
        assertEquals("Germany (DE)", find(facts, S.RI_REGION).copy);
        assertEquals(RegionFlag.of("DE"), find(facts, S.RI_REGION).flag);
        assertEquals("4,294,967,296", find(facts, S.VIDEO_VIEWS).value);
        assertEquals("4294967296", find(facts, S.VIDEO_VIEWS).copy);
        assertEquals("65372", find(facts, S.VIDEO_LIKES).copy);
        assertEquals("752", find(facts, S.VIDEO_COMMENTS).copy);
        assertEquals("3091", find(facts, S.VIDEO_SHARES).copy);
        assertEquals("853", find(facts, S.VIDEO_SAVES).copy);
    }

    @Test public void imagePostsDoNotShowSyntheticVideoAndWrongPostCountersAreIgnored() {
        Post post = new Post();
        post.carousel = true;
        post.created = Long.MAX_VALUE;
        post.statsId = "another";
        post.region = "ZZ";
        List<VideoInfo.Fact> facts = read(post);
        assertEquals(1, facts.size());
        assertEquals(S.RI_REGION, facts.get(0).name);
    }

    @Test public void missingPrivateOrInvalidCountersAreOmitted() {
        assertTrue(read(null).isEmpty());
        assertTrue(read(new Object() {
            public Object getStatistics() { return this; }
            public long getPlayCount() { return -1; }
            public long getCommentCount() { return 0; }
            public String getDiggCount() { return "unknown"; }
            public Object getVideo() { return this; }
            public long getWidth() { return 1920; }
            public long getHeight() { return -1; }
            public long getDuration() { throw new IllegalStateException(); }
        }).isEmpty());
    }

    @Test public void durationUsesMillisecondsAndSupportsHourLongVideos() {
        assertNull(VideoInfo.duration(0));
        assertNull(VideoInfo.duration(Long.MAX_VALUE));
        assertEquals("0:01", VideoInfo.duration(750));
        assertEquals("0:59", VideoInfo.duration(59_994));
        assertEquals("1:00", VideoInfo.duration(60_000));
        assertEquals("1:01:01", VideoInfo.duration(3_661_000));
    }
}
