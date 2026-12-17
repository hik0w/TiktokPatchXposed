package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Color;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Reproduce issue #21 with Android views but no TikTok process or personal data. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FeedLabelUiTest {
    private static final int TIME_ID = 0x7f020011;
    private static final long CREATED = 1_715_000_000L;
    private ActivityController<Activity> lifecycle;
    private LinearLayout feed;
    private TextView name, time;
    private final Panel panel = new Panel();
    private Method show;

    private static final class Author {
        String handle = "tester";
        String nickname = "Test";
        String region = "DE";
        public String getUniqueId() { return handle; }
        public String getNickname() { return nickname; }
        public String getRegion() { return region; }
    }

    private static final class Post {
        final Author author = new Author();
        String region;
        long created = CREATED;
        public Author getAuthor() { return author; }
        public String getRegion() { return region; }
        public long getCreateTime() { return created; }
    }

    private final class Panel {
        final Post post = new Post();
        public Post current() { return post; }
        public Activity getActivity() { return lifecycle.get(); }
        public View pager() { return feed; }
    }

    private static void set(String key, Object value) throws Exception {
        Field field = AuthorRegion.class.getDeclaredField(key);
        field.setAccessible(true);
        field.set(null, value);
    }

    @Before public void setup() throws Exception {
        lifecycle = Robolectric.buildActivity(Activity.class).setup();
        Activity context = lifecycle.get();
        feed = new LinearLayout(context);
        feed.setOrientation(LinearLayout.VERTICAL);
        name = new TextView(context);
        name.setText("@tester");
        time = new TextView(context);
        time.setMinHeight(44);
        time.setId(TIME_ID);
        time.setText(" · 5 д.");
        feed.addView(name);
        feed.addView(time);
        context.setContentView(feed);
        Prefs.set(Prefs.AUTHOR_REGION, true);
        Prefs.set(Prefs.REGION_DETAILS, false);
        Prefs.set(Prefs.EXACT_TIME, false);
        I18n.use(Locale.forLanguageTag("ru-RU"));
        set("currentAweme", Reflect.method(Panel.class, "current"));
        set("pager", Reflect.method(Panel.class, "pager"));
        set("dateId", TIME_ID);
        show = AuthorRegion.class.getDeclaredMethod("show", Object.class);
        show.setAccessible(true);
    }

    @After public void close() {
        lifecycle.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);
    }

    private void render() throws Exception {
        settle();
        assertTrue(name.isShown());
        show.invoke(null, panel);
        settle();
    }

    @Test public void missingResourceDoesNotMakeEveryUnidentifiedViewATimeLabel() throws Exception {
        set("dateId", View.NO_ID);
        time.setId(View.NO_ID);
        time.setText("Caption");
        render();
        assertEquals("@tester 🇩🇪", name.getText().toString());
        assertEquals("Caption", time.getText().toString());
    }

    @Test public void aVisibleButEmptySlotFallsBackToTheName() throws Exception {
        time.setText("");
        render();
        assertEquals("", time.getText().toString());
        assertEquals("@tester 🇩🇪", name.getText().toString());
    }

    @Test public void emptySeparatorIsNotADate() throws Exception {
        time.setText(" \u200f·\u00a0");
        render();
        assertEquals(" \u200f·\u00a0", time.getText().toString());
        assertEquals("@tester 🇩🇪", name.getText().toString());
    }

    @Test public void noDateLineCanShowExactTimeWithoutARegion() throws Exception {
        time.setVisibility(View.GONE);
        Prefs.set(Prefs.AUTHOR_REGION, false);
        Prefs.set(Prefs.EXACT_TIME, true);
        render();
        assertEquals("@tester · " + ExactTime.format(CREATED * 1000), name.getText().toString());
    }

    @Test public void repeatedDrawsPreserveStylesAndDoNotDuplicateMetadata() throws Exception {
        time.setVisibility(View.GONE);
        Prefs.set(Prefs.EXACT_TIME, true);
        SpannableString styled = new SpannableString("@tester");
        ForegroundColorSpan color = new ForegroundColorSpan(Color.RED);
        styled.setSpan(color, 0, styled.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        name.setText(styled);
        render();
        render();
        assertEquals("@tester · " + ExactTime.format(CREATED * 1000) + " 🇩🇪", name.getText().toString());
        assertTrue(name.getText() instanceof Spanned);
        assertEquals(styled.length(), ((Spanned) name.getText()).getSpanEnd(color));
    }

    @Test public void aNewPostWithTheSameNameCannotKeepThePreviousFlag() throws Exception {
        time.setVisibility(View.GONE);
        render();
        assertEquals("@tester 🇩🇪", name.getText().toString());
        panel.post.author.region = null;
        render();
        assertEquals("@tester", name.getText().toString());
    }

    @Test public void aRealDateReplacesTheFallbackAndRetainsItsOwnText() throws Exception {
        time.setVisibility(View.GONE);
        render();
        time.setVisibility(View.VISIBLE);
        render();
        assertEquals("@tester", name.getText().toString());
        assertEquals(" · 5 д. 🇩🇪", time.getText().toString());
    }

    @Test public void aDifferentCreatorWhoseNameStartsTheSameNeverInheritsTheFlag() throws Exception {
        time.setVisibility(View.GONE);
        render();
        name.setText("@tester2");
        settle();
        assertEquals("@tester2", name.getText().toString());
    }

    @Test public void aFlagTypedByTheAuthorIsNotOurSuffix() throws Exception {
        time.setVisibility(View.GONE);
        panel.post.author.nickname = "Test 🇯🇵";
        name.setText(panel.post.author.nickname);
        render();
        assertEquals("Test 🇯🇵 🇩🇪", name.getText().toString());
    }

    @Test public void unknownResourceWithAnInlineDateNeedsNoSecondDateOrFlag() throws Exception {
        set("dateId", View.NO_ID);
        time.setId(View.NO_ID);
        Prefs.set(Prefs.EXACT_TIME, true);
        String already = " · " + ExactTime.format(CREATED * 1000) + " 🇩🇪";
        time.setText(already);
        render();
        assertEquals("@tester", name.getText().toString());
        assertEquals(already, time.getText().toString());
    }

    @Test public void whenTheNicknameIsAbsentARegionDoesNotDecorateACaption() throws Exception {
        time.setVisibility(View.GONE);
        name.setText("A clip by @tester");
        render();
        assertEquals("A clip by @tester", name.getText().toString());
    }

    @Test public void invalidTimeDoesNotEraseAValidFlagOrDisplayTheEpoch() throws Exception {
        time.setVisibility(View.GONE);
        Prefs.set(Prefs.EXACT_TIME, true);
        panel.post.created = 0;
        render();
        assertEquals("@tester 🇩🇪", name.getText().toString());
    }

    @Test public void aVisibleCounterIsNeverReplacedWithTheCreationDate() throws Exception {
        Prefs.set(Prefs.EXACT_TIME, true);
        time.setText(" · 23K");
        render();
        assertEquals("@tester", name.getText().toString());
        assertEquals(" · 23K 🇩🇪", time.getText().toString());
    }


    private void profile() throws Exception {
        set("profileUser", new java.lang.ref.WeakReference<>(panel.post.author));
        set("accountName", new java.lang.ref.WeakReference<>(name));
        Method mark = AuthorRegion.class.getDeclaredMethod("markProfile");
        mark.setAccessible(true);
        mark.invoke(null);
        settle();
    }

    @Test public void profileReusedForALongerHandleLosesItsFlag() throws Exception {
        profile();
        assertEquals("@tester 🇩🇪", name.getText().toString());
        name.setText("@tester2");
        settle();
        profile();
        assertEquals("@tester2", name.getText().toString());
    }

    @Test public void sameProfileWithoutCountryCannotKeepAStaleFlagOrCard() throws Exception {
        Prefs.set(Prefs.REGION_DETAILS, true);
        profile();
        assertEquals("@tester 🇩🇪", name.getText().toString());
        panel.post.author.region = null;
        profile();
        assertEquals("@tester", name.getText().toString());
        assertNull(Hooks.getExtra(name, "com.golda.patchertiktok.regionSource"));
    }

    @Test public void profileNicknameKeepsItsOwnFlagOnRebind() throws Exception {
        panel.post.author.nickname = "Test 🇯🇵";
        name.setText(panel.post.author.nickname);
        profile();
        profile();
        assertEquals("Test 🇯🇵 🇩🇪", name.getText().toString());
        Prefs.set(Prefs.AUTHOR_REGION, false);
        profile();
        assertEquals("Test 🇯🇵", name.getText().toString());
    }

    @Test public void decoratingTheNativeTimePreservesItsSpans() throws Exception {
        SpannableString styled = new SpannableString(" · 5 д.");
        ForegroundColorSpan color = new ForegroundColorSpan(Color.RED);
        styled.setSpan(color, 3, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        time.setText(styled);
        render();
        assertEquals(" · 5 д. 🇩🇪", time.getText().toString());
        assertTrue(time.getText() instanceof Spanned);
        assertEquals(3, ((Spanned) time.getText()).getSpanStart(color));
        assertEquals(4, ((Spanned) time.getText()).getSpanEnd(color));
    }

    @Test public void aCommentCannotUseAPrefixOrTheBodyAsTheName() throws Exception {
        name.setText("Testimony");
        time.setText("Test is the first word of the comment");
        Method find = CommentAuthor.class.getDeclaredMethod("nameLabel", android.view.ViewGroup.class, String.class);
        find.setAccessible(true);
        assertNull(find.invoke(null, feed, "Test"));
        name.setText("Test");
        assertSame(name, find.invoke(null, feed, "Test"));
    }

    private static final class Comment {
        final Author user = new Author();
        public Author getUser() { return user; }
    }

    private static final class CommentCell {
        public View itemView;
        Comment comment = new Comment();
        public Comment getComment() { return comment; }
    }

    @SuppressWarnings("unchecked")
    @Test public void delayedBindsNeverDecorateTheNextCommentWithTheSameNickname() throws Exception {
        CommentCell cell = new CommentCell();
        cell.itemView = feed;
        Field item = CommentAuthor.class.getDeclaredField("itemView");
        item.setAccessible(true);
        Field getters = CommentAuthor.class.getDeclaredField("COMMENTS");
        getters.setAccessible(true);
        java.util.List<Method> methods = (java.util.List<Method>) getters.get(null);
        Method get = Reflect.method(CommentCell.class, "getComment");
        Method bound = CommentAuthor.class.getDeclaredMethod("bound", Object.class);
        bound.setAccessible(true);
        Object previous = item.get(null);
        item.set(null, Reflect.field(CommentCell.class, "itemView"));
        methods.add(get);
        try {
            Prefs.set(Prefs.COMMENT_HANDLE, true);
            name.setText("Test");
            bound.invoke(null, cell);
            cell.comment = new Comment();
            cell.comment.user.handle = "second";
            cell.comment.user.region = "BR";
            bound.invoke(null, cell);
            settle();
            assertEquals("Test @second 🇧🇷", name.getText().toString());
            bound.invoke(null, cell);
            settle();
            assertEquals("Test @second 🇧🇷", name.getText().toString());
            cell.comment = null;
            bound.invoke(null, cell);
            settle();
            assertEquals("Test", name.getText().toString());
        } finally {
            methods.remove(get);
            item.set(null, previous);
        }
    }

    @Test public void doNotInventAUserRegionInCommentsFromVideoMetadata() throws Exception {
        panel.post.author.handle = "post-only";
        name.setText("@post-only");
        panel.post.author.region = null;
        panel.post.region = "BR";
        render();
        assertEquals(" · 5 д. 🇧🇷", time.getText().toString());
        assertNull(AuthorRegion.seen("post-only"));
    }
}
