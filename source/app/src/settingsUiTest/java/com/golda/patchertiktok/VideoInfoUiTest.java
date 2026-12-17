package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-notnight-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VideoInfoUiTest {
    private ActivityController<Activity> screen;
    private Activity activity;
    private TextView date;
    private VideoInfoTest.Post post;

    public Object getCurrentPost() { return post; }

    @Before public void start() {
        screen = Robolectric.buildActivity(Activity.class).setup();
        activity = screen.get();
        I18n.use(Locale.forLanguageTag("ru-RU"));
        Prefs.set(Prefs.VIDEO_INFO, false);
        date = new TextView(activity);
        date.setText(" · 4 д. " + RegionFlag.of("DE"));
        activity.setContentView(date);
        post = new VideoInfoTest.Post();
        settle();
    }

    @After public void stop() {
        Dialog shown = ShadowDialog.getLatestDialog();
        if (shown != null) shown.dismiss();
        Prefs.set(Prefs.VIDEO_INFO, false);
        screen.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }

    private void bind() {
        VideoInfoTap.bind(date, this, Reflect.method(getClass(), "getCurrentPost"), post);
    }

    private static View find(View v, String text) {
        if (text == null && v instanceof ScrollView) return v;
        if (text != null && v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private View open(String name) throws Exception {
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        bind();
        assertEquals(0, post.statsReads);
        assertTrue(date.performClick());
        settle();
        assertEquals(1, post.statsReads);
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog != null && dialog.isShowing());
        View root = dialog.getWindow().getDecorView();
        assertNotNull(find(root, I18n.get(S.VIDEO_INFO)));
        assertNotNull(find(root, "1080 × 1920"));
        assertNotNull(find(root, "Германия"));
        assertNotNull(find(root, "Япония"));
        assertNotNull(find(root, I18n.get(S.CLOSE_PANEL)));
        String path = System.getProperty("settings.screens");
        if (path != null) {
            File dir = new File(path);
            assertTrue(dir.isDirectory() || dir.mkdirs());
            Bitmap shot = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            try (FileOutputStream out = new FileOutputStream(new File(dir,
                    name + "-api" + android.os.Build.VERSION.SDK_INT + ".png"))) {
                root.draw(new Canvas(shot));
                assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, out));
            } finally {
                shot.recycle();
            }
        }
        return root;
    }

    @Test public void disabledAndExistingHostClicksAreLeftAlone() {
        bind();
        assertFalse(date.hasOnClickListeners());
        int[] host = {0};
        date.setOnClickListener(v -> host[0]++);
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        date.performClick();
        assertEquals(1, host[0]);
        assertEquals(0, post.statsReads);
        assertNull(ShadowDialog.getLatestDialog());
    }

    @Test public void hostDateTapStillWorksAndHoldingOpensOurSheet() {
        int[] host = {0};
        date.setOnClickListener(view -> host[0]++);
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        assertTrue(date.performClick());
        assertEquals(1, host[0]);
        assertNull(ShadowDialog.getLatestDialog());
        assertTrue(date.performLongClick());
        settle();
        assertEquals(1, post.statsReads);
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        assertEquals(1, host[0]);
        Prefs.set(Prefs.VIDEO_INFO, false);
        settle();
        assertFalse(date.isLongClickable());
        assertTrue(date.performClick());
        assertEquals(2, host[0]);
    }

    @Test public void existingLongClickAndReplacementListenersBelongToTheHost() {
        int[] host = {0};
        date.setOnLongClickListener(v -> { host[0]++; return true; });
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        assertTrue(date.performLongClick());
        assertEquals(1, host[0]);
        assertNull(ShadowDialog.getLatestDialog());
        date.setOnLongClickListener(null);
        date.setLongClickable(false);
        bind();
        date.setOnLongClickListener(v -> { host[0]++; return true; });
        Prefs.set(Prefs.VIDEO_INFO, false);
        settle();
        assertTrue(date.performLongClick());
        assertEquals(2, host[0]);
        assertEquals(0, post.statsReads);
    }

    @Test public void recyclingNavigatingAwayOrTurningOffInvalidatesTheOldTarget() {
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        assertTrue(date.hasOnClickListeners());
        VideoInfoTest.Post old = post;
        post = new VideoInfoTest.Post();
        date.performClick();
        assertEquals(0, old.statsReads);
        assertEquals(0, post.statsReads);
        bind();
        date.setText(" · 1 д.");
        date.performClick();
        assertNull(ShadowDialog.getLatestDialog());
        Prefs.set(Prefs.VIDEO_INFO, false);
        settle();
        assertFalse(date.hasOnClickListeners());
        assertFalse(date.isClickable());
    }

    @Test public void aNewHostActionSurvivesCleanup() {
        Prefs.set(Prefs.VIDEO_INFO, true);
        bind();
        int[] host = {0};
        date.setOnClickListener(v -> host[0]++);
        Prefs.set(Prefs.VIDEO_INFO, false);
        date.performClick();
        assertEquals(1, host[0]);
    }

    @Test public void oneTapOneSheetAndOnlyTheSelectedValueIsCopied() throws Exception {
        View root = open("video-about-light");
        Dialog before = ShadowDialog.getLatestDialog();
        assertTrue(date.performClick());
        assertSame(before, ShadowDialog.getLatestDialog());
        assertEquals(1, post.statsReads);
        String shown = java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru-RU")).format(4294967296L);
        View value = find(root, shown);
        assertNotNull(value);
        assertTrue(((View) value.getParent()).performClick());
        settle();
        assertFalse(before.isShowing());
        ClipboardManager board = activity.getSystemService(ClipboardManager.class);
        assertEquals("4294967296", board.getPrimaryClip().getItemAt(0).getText().toString());
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void scrollingBackToTheTopDoesNotDismissTheSheetOnLowRam() throws Exception {
        ActivityManager memory = activity.getSystemService(ActivityManager.class);
        shadowOf(memory).setIsLowRamDevice(true);
        try {
            View root = open("video-about-dark");
            ScrollView scroll = (ScrollView) find(root, null);
            assertNotNull(scroll);
            scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
            assertTrue(scroll.canScrollVertically(-1));
            ViewGroup sheet = (ViewGroup) scroll.getParent();
            assertEquals(1f, sheet.getAlpha(), 0f);
            float y = scroll.getTop() + 5;
            MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 20, y, 0);
            MotionEvent move = MotionEvent.obtain(0, 75, MotionEvent.ACTION_MOVE, 20, y + 100, 0);
            try {
                assertFalse(sheet.onInterceptTouchEvent(down));
                assertFalse(sheet.onInterceptTouchEvent(move));
            } finally { down.recycle(); move.recycle(); }
            assertTrue(find(root, I18n.get(S.CLOSE_PANEL)).performClick());
            assertFalse(ShadowDialog.getLatestDialog().isShowing());
        } finally {
            shadowOf(memory).setIsLowRamDevice(false);
        }
    }
}
