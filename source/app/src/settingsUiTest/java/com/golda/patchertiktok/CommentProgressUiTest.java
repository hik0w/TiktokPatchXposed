package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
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
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowNotificationManager;

import java.text.NumberFormat;
import java.text.ParseException;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-notnight-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class CommentProgressUiTest {
    private ActivityController<Activity> screen;
    private Activity host;
    private View decor;
    private CommentProgress progress;
    private CommentExport job;
    private static final String PATH = "Download/comments_7601015743739628822";

    @Before public void setup() throws Exception {
        I18n.use(Locale.forLanguageTag("ru-RU"));
        screen = Robolectric.buildActivity(Activity.class).setup();
        host = screen.get();
        decor = host.getWindow().getDecorView();
        job = new CommentExport(new Object(), new DownloadName.Info("sample", null, "7601015743739628822", 0), false);
        progress = new CommentProgress(host.getApplication(), job, "sample");
        progress.start(host);
    }

    @After public void cleanup() {
        if (progress != null) progress.finish(null);
        screen.pause().stop().destroy();
        I18n.use(Locale.ENGLISH);
    }

    private void finish(String path) {
        progress.finish(path);
        progress = null;
    }

    private static void advance(int seconds) {
        shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS);
    }

    private static <T extends View> T find(View root, Class<T> type, String text) {
        if (type.isInstance(root) && (text == null || text.contentEquals(((TextView) root).getText())))
            return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T match = find(group.getChildAt(i), type, text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static TextView label(View root, String text) {
        TextView value = find(root, TextView.class, text);
        assertNotNull(text, value);
        return value;
    }

    private CommentBar bar() { return find(decor, CommentBar.class, null); }

    private Dialog expand() {
        assertTrue(bar().performClick());
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    @Test public void liveCountsTrackTheCurrentThreadAndMinimizingDoesNotStop() throws ParseException {
        assertTrue(find(bar(), ProgressBar.class, null).isIndeterminate());
        label(bar(), I18n.get(S.DL_COMMENTS_STARTED));
        job.roots = 7;
        job.replies.set(3);
        job.expectedTotal = 40;
        job.phase = CommentExport.Phase.REPLIES;
        advance(1);
        assertEquals(25, find(bar(), ProgressBar.class, null).getProgress());
        label(bar(), I18n.get(S.DL_GET_REPLIES));
        label(bar(), "00:01");
        Dialog dialog = expand();
        View detail = dialog.getWindow().getDecorView();
        label(detail, "@sample");
        label(detail, "7");
        label(detail, "3");
        label(detail, "10 / 40");
        job.replies.set(7);
        advance(1);
        label(detail, "14 / 40");
        TextView row = label(detail, I18n.get(S.DL_RATE));
        TextView value = (TextView) ((ViewGroup) row.getParent()).getChildAt(1);
        String speed = value.getText().toString();
        // The layout and dialog animations also advance the test clock by a few frames.
        assertEquals(7d, NumberFormat.getInstance(I18n.locale()).parse(speed).doubleValue(), 0.2);
        label(detail, "00:02");
        label(detail, I18n.get(S.DL_MINIMIZE)).performClick();
        advance(1);
        assertFalse(dialog.isShowing());
        assertFalse(job.stopped);
        job.replies.set(33);
        advance(1);
        assertTrue(find(bar(), ProgressBar.class, null).isIndeterminate());
        assertFalse(bar().getContentDescription().toString().contains("100%"));
        finish(PATH);
        label(bar(), PATH);
        assertEquals(View.GONE, find(bar(), ProgressBar.class, null).getVisibility());
        advance(6);
        assertNull(bar());
    }

    @Test @Config(qualifiers = "ru-rRU-w800dp-h360dp-land-night-xhdpi")
    public void shortScreensScrollTheStatsAndKeepBothActionsVisible() {
        View detail = expand().getWindow().getDecorView();
        advance(1);
        ScrollView scroll = find(detail, ScrollView.class, null);
        assertTrue(scroll.canScrollVertically(1));
        for (S action : new S[]{S.DL_COMMENTS_STOP, S.DL_MINIMIZE}) {
            TextView button = label(detail, I18n.get(action));
            Rect visible = new Rect();
            assertTrue(button.getGlobalVisibleRect(visible));
            assertEquals(button.getHeight(), visible.height());
        }
    }

    @Test public void slowResponseAndStopHaveDistinctStatesAndKeepThePartialResult() {
        job.lastResponse = System.nanoTime() - TimeUnit.SECONDS.toNanos(6);
        job.roots = 3;
        advance(1);
        label(bar(), I18n.get(S.DL_WAITING));
        Dialog dialog = expand();
        label(dialog.getWindow().getDecorView(), I18n.get(S.DL_COMMENTS_STOP)).performClick();
        assertTrue(job.stopped);
        label(bar(), I18n.get(S.DL_FINISHING));
        job.partial = true;
        finish(PATH);
        assertFalse(dialog.isShowing());
        label(bar(), String.format(I18n.locale(), I18n.get(S.DL_COMMENTS_PARTIAL), "3"));
        bar().performClick();
        assertNull(bar());
    }

    @Test public void delayAndFileProgressShowWhyTheCommentCountIsUnchanged() {
        job.roots = 3;
        job.retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        advance(1);
        assertTrue(bar().getContentDescription().toString().contains("Повтор через"));
        job.retryAt = 0;
        job.files = 4;
        job.saved.set(2);
        job.phase = CommentExport.Phase.MEDIA;
        advance(1);
        label(bar(), I18n.get(S.DL_GET_FILES));
        View detail = expand().getWindow().getDecorView();
        label(detail, "2 / 4");
        job.saved.incrementAndGet();
        advance(1);
        label(detail, "3 / 4");
        job.partial = true;
        finish(PATH);
        assertTrue(bar().getContentDescription().toString().contains("Вложения 3 / 4"));
    }

    @Test public void activityTransitionsDetachTheSheetAndDoNotResurrectAFinishedJob() {
        Dialog dialog = expand();
        screen.pause().stop();
        assertFalse(dialog.isShowing());
        assertNull(bar());
        screen.restart().start().resume().visible();
        assertNotNull(bar());
        finish(null);
        label(bar(), I18n.get(S.DL_FAILED));
        advance(6);
        screen.pause().stop().restart().start().resume().visible();
        assertNull(bar());
    }

    @Test public void cancellingBeforeTheFirstPageShowsCancelledStatus() {
        job.stop();
        finish(null);
        label(bar(), I18n.get(S.DL_CANCELLED));
    }

    @Test public void permittedNotificationShowsOnlyCountsAndBecomesAFinalResultInBackground() {
        shadowOf(host.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowNotificationManager manager = shadowOf(host.getSystemService(NotificationManager.class));
        manager.setNotificationsEnabled(true);
        job.roots = 8;
        job.expectedTotal = 20;
        advance(2);
        assertEquals(1, manager.getAllNotifications().size());
        Notification running = manager.getAllNotifications().get(0);
        assertEquals(40, running.extras.getInt(Notification.EXTRA_PROGRESS));
        assertEquals(Notification.VISIBILITY_PRIVATE, running.visibility);
        assertTrue((running.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        assertFalse(running.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("sample"));
        screen.pause().stop();
        finish(PATH);
        assertEquals(1, manager.getAllNotifications().size());
        Notification done = manager.getAllNotifications().get(0);
        assertEquals(0, done.flags & Notification.FLAG_ONGOING_EVENT);
        assertTrue(done.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("8"));
        screen.restart().start().resume().visible();
    }

    @Test public void finishingInForegroundClearsTheNotificationAndReplacesThePreviousBar() {
        shadowOf(host.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowNotificationManager manager = shadowOf(host.getSystemService(NotificationManager.class));
        manager.setNotificationsEnabled(true);
        advance(2);
        assertEquals(1, manager.getAllNotifications().size());
        finish(PATH);
        assertTrue(manager.getAllNotifications().isEmpty());
        CommentBar result = bar();
        progress = new CommentProgress(host.getApplication(), job, "");
        progress.start(host);
        assertNull(result.getParent());
        advance(6);
        label(bar(), "00:06");
    }

    @Test public void deniedNotificationsLeaveTheLiveBarWorking() {
        shadowOf(host.getApplication()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowNotificationManager manager = shadowOf(host.getSystemService(NotificationManager.class));
        manager.setNotificationsEnabled(true);
        advance(3);
        assertTrue(manager.getAllNotifications().isEmpty());
        label(bar(), "00:03");
        finish(PATH);
        label(bar(), PATH);
        assertTrue(manager.getAllNotifications().isEmpty());
    }
}
