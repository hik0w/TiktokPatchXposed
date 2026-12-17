package com.golda.patchertiktok;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Dialog;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
public class CompactCommentMenuUiTest {
    static final class Comment { }
    static final class Args { Comment pressed = new Comment(); }
    static final class Menu {
        static Args source;
        public void bind(List<?> items) { }
        public void dismiss() { }
        public void update(Object other) { }
    }
    static final class Ambiguous {
        static Args first, second;
        public void bind(List<?> items) { }
        public void extra(List<?> items) { }
    }
    public interface Click { Object invoke(); }
    private static final class Row {
        final String title;
        final Integer icon;
        final Click click;
        final int defaults;
        Row(String name, Integer icon, String title, Click click, Object style, int defaults) {
            assertEquals("", name);
            assertNull(style);
            this.icon = icon;
            this.title = title;
            this.click = click;
            this.defaults = defaults;
        }
    }

    @Test public void menuDiscoveryRequiresOneSourceAndOneListMethod() {
        assertEquals("bind", CompactCommentMenu.binding(Menu.class).getName());
        assertNull(CompactCommentMenu.binding(Ambiguous.class));
        assertNull(CompactCommentMenu.source(Ambiguous.class, Comment.class));
        assertNull(CompactCommentMenu.source(Menu.class, String.class));
        CompactCommentMenu.Source source = CompactCommentMenu.source(Menu.class, Comment.class);
        assertNotNull(source);
        Menu.source = null;
        assertNull(source.read());
        Menu.source = new Args();
        assertSame(Menu.source.pressed, source.read());
        Menu.source = null;
        assertNull(source.read());
    }

    @Test public void callbackOnlyRunsForTheOpenMenuAndTheOriginalComment() {
        try (ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup()) {
            Dialog dialog = new Dialog(screen.get());
            int[] calls = {0};
            Menu.source = new Args();
            CompactCommentMenu.Source source = CompactCommentMenu.source(Menu.class, Comment.class);
            Object pressed = source.read();
            AtomicBoolean spent = new AtomicBoolean();
            Runnable click = CompactCommentMenu.callback(dialog, source, pressed, spent, () -> calls[0]++);
            click.run();
            assertEquals(0, calls[0]);
            dialog.show();
            Menu.source = new Args();
            click.run();
            assertTrue(dialog.isShowing());
            assertEquals(0, calls[0]);
            Runnable next = CompactCommentMenu.callback(dialog, source, source.read(), spent, () -> calls[0]++);
            next.run();
            next.run();
            assertFalse(dialog.isShowing());
            assertEquals(1, calls[0]);
        } finally { Menu.source = null; }
    }

    @Test public void aRowOnlyRunsTheActionWhenInvokedAndNeverImpersonatesANativeAction() {
        assertNull(CompactCommentMenu.constructor(Row.class));
        int[] calls = {0};
        Row row = (Row) CompactCommentMenu.create(Row.class.getDeclaredConstructors()[0],
                "Выделить текст", 55, () -> calls[0]++);
        assertNotNull(row);
        assertEquals("Выделить текст", row.title);
        assertEquals(Integer.valueOf(55), row.icon);
        assertEquals(17, row.defaults);
        assertTrue(row.click.equals(row.click));
        assertFalse(row.click.equals(null));
        assertNotNull(row.click.toString());
        assertEquals(0, calls[0]);
        row.click.invoke();
        assertEquals(1, calls[0]);
    }
}
