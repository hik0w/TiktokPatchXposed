package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** Model reads on a synthetic post. A disabled filter must not visit its part of the model. */
public class ContentFilterTest {
    static final class Post {
        final List<String> reads = new ArrayList<>();
        long likes = 55, views = 900;
        String region = "us", videoRegion = "fr", handle = "author", name = "User";
        String desc = "new video";
        boolean author = true, stats = true;
        List<Tag> tags = Arrays.asList(new Tag("first"), new Tag("Travel"), new Tag("last"));
        final class Tag {
            final String tag;
            Tag(String value) { tag = value; }
            public String getHashTagName() { reads.add("tag:" + tag); return tag; }
        }
        final class Author {
            public String getUniqueId() { reads.add("handle"); return handle; }
            public String getNickname() { reads.add("nickname"); return name; }
            public String getRegion() { reads.add("region"); return region; }
        }
        public Object getAuthor() { reads.add("author"); return author ? new Author() : null; }
        public String getRegion() { reads.add("videoRegion"); return videoRegion; }
        public Object getStatistics() { reads.add("statistics"); return stats ? this : null; }
        public long getDiggCount() { reads.add("likes"); return likes; }
        public long getPlayCount() { reads.add("views"); return views; }
        public String getDesc() { reads.add("description"); return desc; }
        public List<Tag> getTextExtra() { reads.add("tags"); return tags; }
    }

    private static boolean hidden(Object post, FilterRules rules) {
        return ContentFilter.match(post, rules) != ContentFilter.Match.KEEP;
    }

    private static void check(Post post, FilterRules rules, boolean result, String... calls) {
        post.reads.clear();
        assertEquals(result, hidden(post, rules));
        assertEquals(Arrays.asList(calls), post.reads);
    }

    @Test public void unusedPartsOfThePostAreNeverRead() {
        Post post = new Post();
        check(post, FilterRules.NONE, false);
        check(post, FilterRules.parse("", "", 10, 0), false, "statistics", "likes");
        check(post, FilterRules.parse("", "", 0, 1000), true, "statistics", "views");
        check(post, FilterRules.parse("", "", 0, 0, "US"), true, "author", "region");
        check(post, FilterRules.parse("", "@author", 0, 0), true, "author", "handle");
        check(post, FilterRules.parse("", "user", 0, 0), true, "author", "handle", "nickname");
        check(post, FilterRules.parse("video", "", 0, 0), true, "description");
        check(post, FilterRules.parse("#travel", "", 0, 0), true, "description", "tags", "tag:first", "tag:Travel");
    }

    @Test public void shortCircuitsAsSoonAsAnyEnabledRuleMatches() {
        Post post = new Post();
        FilterRules rules = FilterRules.parse("video", "@author", 60, 950, "us");
        check(post, rules, true, "author", "region");
        post.region = "de";
        check(post, rules, true, "author", "region", "videoRegion", "statistics", "likes");
        post.likes = 70;
        check(post, rules, true, "author", "region", "videoRegion", "statistics", "likes", "views");
        post.stats = false;
        check(post, rules, true, "author", "region", "videoRegion", "statistics", "handle");
        post.region = "";
        check(post, rules, true, "author", "region", "videoRegion", "statistics", "handle");
        post.author = false;
        check(post, rules, true, "author", "videoRegion", "statistics", "description");
    }

    @Test public void missingMetadataIsNotTreatedAsZeroOrAsAKeyword() {
        Post post = new Post();
        post.stats = false;
        post.author = false;
        post.desc = null;
        post.tags = Arrays.asList(null, post.new Tag(""), post.new Tag(null));
        assertFalse(hidden(post, FilterRules.parse("#tag, text", "Somebody", 100, 200, "US")));
        assertFalse(hidden(new Object(), FilterRules.parse("#tag", "@test", 1, 200, "FR")));
        assertTrue(hidden(post, FilterRules.parse("", "", 0, 0, "fr")));
        assertFalse(hidden(null, FilterRules.parse("x", "", 0, 0)));
    }

    @Test public void modelAndExplicitFieldsAgreeOnRandomCombinations() {
        Random random = new Random(8271);
        for (int n = 0; n < 2000; n++) {
            Post post = new Post();
            post.likes = random.nextInt(110) - 5;
            post.views = random.nextInt(1550) - 5;
            post.stats = random.nextBoolean();
            post.author = random.nextBoolean();
            post.desc = random.nextBoolean() ? "New video #travel" : "another #traveling";
            String token = new String[]{"", "test,#TRAVEL", "last", "video", "#trav", "random"}[random.nextInt(6)];
            FilterRules rules = FilterRules.parse(token, random.nextBoolean() ? "@AUTHOR" : "someone else",
                    random.nextBoolean() ? 50 : 0, random.nextBoolean() ? 1000 : 0, random.nextBoolean() ? "FR" : "");
            if (random.nextBoolean()) post.tags = Collections.emptyList();
            boolean expected = (post.author && rules.hidesCountry(post.region)) || rules.hidesCountry(post.videoRegion)
                    || rules.hides(post.desc, post.tags.isEmpty() ? null : Arrays.asList("first", "Travel", "last"),
                    post.author ? post.handle : null, post.author ? post.name : null,
                    post.stats ? post.likes : -1, post.stats ? post.views : -1);
            assertEquals("post " + n, expected, hidden(post, rules));
        }
    }
}
