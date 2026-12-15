package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/** Real view attachment and window focus, with synthetic reused feed cells. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
@LooperMode(LooperMode.Mode.PAUSED)
public class DoubleTapLikeUiTest {
    public static final class Post { }
    public static final class Item {
        final Post post;
        Item(Post post) { this.post = post; }
        public Post getAweme() { return post; }
    }
    public static final class Proxy {
        Object current;
        Object extra;
    }
    public static final class Source {
        Context context;
        Post post = new Post();
        public Context getContext() { return context; }
        public Post current() { return post; }
    }
    public static final class Comment {
        final Proxy cellProxy = new Proxy();
        View button;
        int count;
        View clicked;
        String origin;
        Runnable callback;
        public View getContentView() { return button; }
        public void open(View button, String origin) {
            count++;
            clicked = button;
            this.origin = origin;
            if (callback != null) callback.run();
        }
    }

    private ActivityController<Activity> controller;
    private FrameLayout rail;
    private final Source source = new Source();
    private DoubleTapComments comments;
    private Method[] path;
    private Comment bound;

    @Before public void setup() throws Exception {
        controller = Robolectric.buildActivity(Activity.class).setup();
        source.context = controller.get();
        rail = new FrameLayout(controller.get());
        controller.get().setContentView(rail);
        comments = new DoubleTapComments(Item.class, Comment.class.getMethod("open", View.class, String.class));
        path = new Method[]{Source.class.getMethod("current")};
        bound = add(source.post);
        controller.windowFocusChanged(true);
        assertTrue(controller.get().hasWindowFocus());
    }

    private Comment add(Post post) {
        Comment comment = new Comment();
        comment.cellProxy.current = new Item(post);
        comment.button = new View(controller.get());
        comment.button.setClickable(true);
        rail.addView(comment.button, new FrameLayout.LayoutParams(64, 64));
        comments.track(comment);
        shadowOf(Looper.getMainLooper()).idle();
        return comment;
    }

    private void tap() { comments.open(source, path); }

    @After public void close() { controller.close(); }

    @Test public void opensOnlyTheCurrentNativeButtonAndNeverClicksTheRail() {
        Comment neighbour = add(new Post());
        int[] unrelated = {0};
        rail.setOnClickListener(v -> unrelated[0]++);
        bound.button.setOnClickListener(v -> unrelated[0]++);
        comments.track(bound);
        tap();
        assertEquals(1, bound.count);
        assertSame(bound.button, bound.clicked);
        assertNull(bound.origin);
        assertEquals(0, neighbour.count);
        assertEquals(0, unrelated[0]);
    }

    @Test public void duplicateAndReentrantEventsCannotOpenTwoSheets() {
        bound.callback = this::tap;
        tap();
        tap();
        assertEquals(1, bound.count);
        shadowOf(Looper.getMainLooper()).idleFor(DoubleTapComments.DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        tap();
        assertEquals(2, bound.count);
    }

    @Test public void recycledCellFollowsTheNewPostAtGestureTime() {
        source.post = new Post();
        tap();
        assertEquals(0, bound.count);
        bound.cellProxy.current = new Item(source.post);
        tap();
        assertEquals(1, bound.count);
    }

    @Test public void noMatchingOrMultipleVisibleTargetsMeansNoAction() {
        Comment other = add(source.post);
        tap();
        assertEquals(0, bound.count + other.count);
        other.button.setVisibility(View.GONE);
        tap();
        assertEquals(1, bound.count);
        assertEquals(0, other.count);
    }

    @Test public void disabledHiddenTransparentOrDetachedButtonsAreIgnored() {
        bound.button.setEnabled(false);
        tap();
        bound.button.setEnabled(true);
        bound.button.setClickable(false);
        tap();
        bound.button.setClickable(true);
        bound.button.setAlpha(0f);
        tap();
        bound.button.setAlpha(1f);
        rail.setVisibility(View.INVISIBLE);
        tap();
        rail.setVisibility(View.VISIBLE);
        rail.removeView(bound.button);
        tap();
        assertEquals(0, bound.count);
    }

    @Test public void transparentAncestorsCannotOpenCommentsOrConsumeTheDebounceWindow() {
        rail.setAlpha(0f);
        assertTrue(bound.button.isShown());
        tap();
        assertEquals(0, bound.count);
        rail.setAlpha(1f);
        tap();
        assertEquals(1, bound.count);
    }

    @Test public void ignoreAStaleOrAmbiguousBindingAndUnknownCaller() {
        bound.cellProxy.extra = new Item(new Post());
        tap();
        bound.cellProxy.extra = null;
        source.context = controller.get().getApplicationContext();
        tap();
        source.context = controller.get();
        source.post = null;
        tap();
        assertEquals(0, bound.count);
    }

    @Test public void noActionWhenAnotherWindowHasFocusOrTheHostIsFinishing() {
        controller.windowFocusChanged(false);
        tap();
        controller.windowFocusChanged(true);
        controller.get().finish();
        tap();
        assertEquals(0, bound.count);
    }
}
