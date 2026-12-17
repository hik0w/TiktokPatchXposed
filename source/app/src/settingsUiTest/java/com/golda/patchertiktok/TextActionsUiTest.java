package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.content.Intent;
import android.widget.EditText;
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
public class TextActionsUiTest {
    private ActivityController<Activity> screen;
    private Activity activity;
    private LinearLayout bubble;
    private TextView text;
    private final Comment model = new Comment();

    private static final class Comment {
        String body = "Инструкция — example.org/guide\nДругие работы — example.org/art?year=2026";
        public String getText() { return body; }
    }

    @Before public void start() {
        screen = Robolectric.buildActivity(Activity.class).setup();
        activity = screen.get();
        I18n.use(Locale.forLanguageTag("ru-RU"));
        Prefs.set(Prefs.COMMENT_ACTIONS, false);
        Prefs.set(Prefs.MESSAGE_LINKS, false);
        text = new TextView(activity);
        text.setText(model.body);
        bubble = new LinearLayout(activity);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.addView(text);
        activity.setContentView(bubble);
        settle();
    }

    @After public void stop() {
        Dialog shown = ShadowDialog.getLatestDialog();
        if (shown != null) shown.dismiss();
        Prefs.set(Prefs.COMMENT_ACTIONS, false);
        Prefs.set(Prefs.MESSAGE_LINKS, false);
        screen.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }

    private static View find(View v, String text) {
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

    private View show(TextActions.Choice choice, String name) throws Exception {
        choice.show(activity);
        settle();
        assertNull(shadowOf(activity).getNextStartedActivity());
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        View root = dialog.getWindow().getDecorView();
        assertNotNull(find(root, I18n.get(choice.title)));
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

    private static void tap(View root, String title) {
        View view = find(root, title);
        assertNotNull(title, view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
        settle();
    }

    @Test public void commentSelectionWorksIndependentlyOfExistingCopyAndMedia() throws Exception {
        assertNull(TextActions.comment(model));
        Prefs.set(Prefs.COMMENT_ACTIONS, true);
        TextActions.Choice choice = TextActions.comment(model);
        assertEquals(2, choice.links.size());
        View root = show(choice, "comment-actions");
        TextView selection = (TextView) find(root, model.body);
        assertTrue(selection.isTextSelectable());
        assertTrue(selection.getLineCount() >= 2);
        assertNotNull(find(root, "https://example.org/guide"));
        tap(root, I18n.get(S.COPY_TEXT));
        ClipboardManager board = activity.getSystemService(ClipboardManager.class);
        assertEquals(model.body, board.getPrimaryClip().getItemAt(0).getText().toString());
        assertNull(shadowOf(activity).getNextStartedActivity());
        model.body = "Текст без ссылки";
        choice = TextActions.comment(model);
        assertEquals(S.SELECT_TEXT, choice.title);
        assertTrue(choice.links.isEmpty());
        model.body = " ";
        assertNull(TextActions.comment(model));
        model.body = "x".repeat(8193);
        assertNull(TextActions.comment(model));
    }

    @Test public void anExistingLongPressMenuKeepsItsRowsAndChecksTheCommentAgain() {
        Prefs.set(Prefs.COMMENT_ACTIONS, true);
        Dialog host = new Dialog(activity);
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView existing = new TextView(activity);
        existing.setText("Original");
        block.addView(existing);
        host.setContentView(block);
        host.show();
        settle();
        CommentMedia.addRows(block, host, model, java.util.Collections.emptyList(), false, TextActions.comment(model));
        assertEquals(2, block.getChildCount());
        assertSame(existing, block.getChildAt(0));
        model.body = "A different comment";
        assertTrue(block.getChildAt(1).performClick());
        settle();
        assertSame(host, ShadowDialog.getLatestDialog());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test @Config(qualifiers = "ru-rRU-w360dp-h800dp-night-xhdpi")
    public void linksInMessagesRequireThePressedVisibleBubbleAndAnExplicitChoice() throws Exception {
        assertNull(TextActions.message(bubble));
        Prefs.set(Prefs.MESSAGE_LINKS, true);
        TextActions.Message item = TextActions.message(bubble);
        assertNotNull(item);
        assertTrue(item.current());
        View root = show(item.choice, "message-links");
        assertNull(find(root, model.body));
        assertNull(find(root, I18n.get(S.COPY_TEXT)));
        tap(root, "https://example.org/art?year=2026");
        Intent opened = shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertTrue(opened.hasCategory(Intent.CATEGORY_BROWSABLE));
        assertEquals("https://example.org/art?year=2026", opened.getDataString());
        assertNull(shadowOf(activity).getNextStartedActivity());
        text.setText("Another message");
        assertFalse(item.current());
        assertNull(TextActions.message(bubble));
    }

    @Test public void noInputFieldsHiddenTextAmbiguousRepliesOrStaleMenuActions() throws Exception {
        Prefs.set(Prefs.MESSAGE_LINKS, true);
        TextView reply = new TextView(activity);
        reply.setText("reply.example.org");
        bubble.addView(reply);
        settle();
        assertNull(TextActions.message(bubble));
        reply.setVisibility(View.GONE);
        EditText draft = new EditText(activity);
        draft.setText("https://draft.example.org");
        bubble.addView(draft);
        settle();
        TextActions.Message selected = TextActions.message(bubble);
        assertNotNull(selected);
        assertEquals(2, selected.choice.links.size());
        View root = show(selected.choice, "message-visible");
        assertNull(find(root, "https://draft.example.org"));
        Prefs.set(Prefs.MESSAGE_LINKS, false);
        assertFalse(selected.current());
        tap(root, "https://example.org/guide");
        assertNull(shadowOf(activity).getNextStartedActivity());
        Prefs.set(Prefs.MESSAGE_LINKS, true);
        text.setVisibility(View.INVISIBLE);
        assertNull(TextActions.message(bubble));
        assertFalse(selected.current());
    }
}
