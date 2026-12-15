package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.view.MotionEvent;
import android.view.View;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class DoubleTapLikeTest {
    private static Hooks.Call tap() { return new Hooks.Call(null, new Object(), null); }

    @Test public void likeRunsTheHostHandlerAndNoCommentAction() {
        Hooks.Call call = tap();
        AtomicInteger clicks = new AtomicInteger();
        DoubleTapLike.dispatch(call, "like", clicks::incrementAndGet);
        assertFalse(call.returnEarly);
        assertEquals(0, clicks.get());
    }

    @Test public void disabledGestureDoesNothingAndSuppressesTheHostLike() {
        Hooks.Call call = tap();
        AtomicInteger clicks = new AtomicInteger();
        DoubleTapLike.dispatch(call, "none", clicks::incrementAndGet);
        assertTrue(call.returnEarly);
        assertNull(call.getResult());
        assertEquals(0, clicks.get());
    }

    @Test public void commentsConsumeTheGestureBeforeOpeningTheNativeSheet() {
        Hooks.Call call = tap();
        boolean[] state = new boolean[2];
        DoubleTapLike.dispatch(call, "comments", () -> {
            state[0] = true;
            state[1] = call.returnEarly;
        });
        assertTrue(state[0]);
        assertTrue(state[1]);
        assertTrue(call.returnEarly);
    }

    @Test public void brokenUnavailableAndUnknownActionsNeverSendALike() {
        Hooks.Call missing = tap(), failed = tap(), unknown = tap();
        DoubleTapLike.dispatch(missing, "comments", null);
        Hooks.before(new Hooks.Hook() {
            @Override protected void before(Hooks.Call call) {
                DoubleTapLike.dispatch(call, "comments", () -> { throw new NoSuchMethodError(); });
            }
        }, failed);
        AtomicInteger clicks = new AtomicInteger();
        DoubleTapLike.dispatch(unknown, "??", clicks::incrementAndGet);
        assertTrue(missing.returnEarly);
        assertTrue(failed.returnEarly);
        assertTrue(unknown.returnEarly);
        assertEquals(0, clicks.get());
    }

    public static final class Post { }
    public interface Cell {
        Post getAweme();
    }
    public interface Pager {
        Cell current();
        Cell preloaded();
    }
    public static final class Feed {
        public Pager page() { return null; }
        public Pager anotherPage() { return null; }
        public static Pager staticPager() { return null; }
        public Post other() { return null; }
        public Post next() { return null; }
    }
    public static final class Landscape {
        public Post playing() { return null; }
        public Post next() { return null; }
    }
    public static final class Comment {
        public void open(View button, String source) { }
        public void unrelated(View button, String source) { }
        public void wrong(String source, View button) { }
        public static void staticAction(View button, String source) { }
    }

    private static String call(Class<?> owner, String name) { return owner.getName() + "#" + name; }

    public static final class Gesture {
        public void handleDoubleClick(MotionEvent event) { }
    }
    public static final class Overloaded {
        public void handleDoubleClick(MotionEvent event) { }
        public void handleDoubleClick(String unrelated) { }
    }
    public static final class Different {
        public boolean handleDoubleClick(MotionEvent event) { return true; }
    }

    @Test public void onlyOneVerifiedGestureCanSupplyACommentRoute() {
        assertTrue(DoubleTapLike.uniqueGesture(Gesture.class.getDeclaredMethods()));
        assertFalse(DoubleTapLike.uniqueGesture(Overloaded.class.getDeclaredMethods()));
        assertFalse(DoubleTapLike.uniqueGesture(Different.class.getDeclaredMethods()));
        assertFalse(DoubleTapLike.uniqueGesture(Feed.class.getDeclaredMethods()));
    }

    @Test public void aWorkingLandscapeHandlerMustNotHideMissingFeedSupport() throws Exception {
        DoubleTapLike.Coverage coverage = new DoubleTapLike.Coverage();
        Method gesture = Gesture.class.getMethod("handleDoubleClick", MotionEvent.class);
        assertTrue(coverage.status().contains("unavailable"));
        coverage.installed(false, gesture, true);
        coverage.installed(true, Overloaded.class.getMethod("handleDoubleClick", String.class), false);
        assertTrue(coverage.status().contains("feed gesture not intercepted"));
        coverage.installed(true, gesture, false);
        assertTrue(coverage.status().contains("feed comment action unavailable"));
        DoubleTapLike.Coverage feedOnly = new DoubleTapLike.Coverage();
        feedOnly.installed(true, gesture, true);
        assertFalse(feedOnly.status().contains("unavailable"));
        assertTrue(feedOnly.status().contains("comment routes=1"));
    }

    @Test public void rejectMixedDirectAndPagerPostsEvenWithMultipleDirectGetters() {
        List<String> mixed = Arrays.asList(call(Feed.class, "page"), call(Pager.class, "current"),
                call(Cell.class, "getAweme"), call(Feed.class, "other"), call(Feed.class, "next"));
        assertNull(DoubleTapLike.postPath(Feed.class, Pager.class, Post.class, mixed.subList(0, 4)));
        assertNull(DoubleTapLike.postPath(Feed.class, Pager.class, Post.class, mixed));
    }

    @Test public void useOnlyGettersCalledByTheFeedGesture() throws Exception {
        Method[] path = DoubleTapLike.postPath(Feed.class, Pager.class, Post.class,
                Arrays.asList(call(Feed.class, "page"), call(Feed.class, "staticPager"),
                        call(Pager.class, "current"), call(Cell.class, "getAweme")));
        assertArrayEquals(new Method[]{Feed.class.getMethod("page"), Pager.class.getMethod("current"),
                Cell.class.getMethod("getAweme")}, path);
    }

    @Test public void refuseAmbiguousOrUnknownFeedCell() {
        List<String> ambiguous = Arrays.asList(call(Feed.class, "page"), call(Pager.class, "current"),
                call(Pager.class, "preloaded"), call(Cell.class, "getAweme"));
        assertNull(DoubleTapLike.postPath(Feed.class, Pager.class, Post.class, ambiguous));
        assertNull(DoubleTapLike.postPath(Feed.class, Pager.class, Post.class, ambiguous.subList(0, 2)));
        assertNull(DoubleTapLike.postPath(Feed.class, Pager.class, Post.class, Arrays.asList(
                call(Feed.class, "page"), call(Feed.class, "anotherPage"),
                call(Pager.class, "current"), call(Cell.class, "getAweme"))));
    }

    @Test public void landscapeUsesTheDirectGetterAndRejectsMultiplePosts() throws Exception {
        String playing = call(Landscape.class, "playing");
        assertArrayEquals(new Method[]{Landscape.class.getMethod("playing")},
                DoubleTapLike.postPath(Landscape.class, null, Post.class, Collections.singletonList(playing)));
        assertNull(DoubleTapLike.postPath(Landscape.class, null, Post.class,
                Arrays.asList(playing, call(Landscape.class, "next"))));
    }

    @Test public void requireExactlyOneCommentClickWithTheExpectedSignature() throws Exception {
        String open = call(Comment.class, "open");
        assertEquals(Comment.class.getMethod("open", View.class, String.class),
                DoubleTapComments.clickMethod(Comment.class, Arrays.asList(open, call(Comment.class, "wrong"),
                        call(Comment.class, "staticAction"))));
        assertNull(DoubleTapComments.clickMethod(Comment.class, Collections.singletonList(call(Feed.class, "open"))));
        assertNull(DoubleTapComments.clickMethod(Comment.class,
                Arrays.asList(open, call(Comment.class, "unrelated"))));
    }
}
