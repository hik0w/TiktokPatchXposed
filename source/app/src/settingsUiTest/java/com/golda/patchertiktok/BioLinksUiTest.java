package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.widget.PopupMenu;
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

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
@LooperMode(LooperMode.Mode.PAUSED)
public class BioLinksUiTest {
    private ActivityController<Activity> screen;
    private Activity activity;
    private TextView bio;

    @Before public void setup() {
        screen = Robolectric.buildActivity(Activity.class).setup();
        activity = screen.get();
        bio = new TextView(activity);
        activity.setContentView(bio);
        bio.setText("Мои работы • example.com/art?sort=new");
        Prefs.set(Prefs.BIO_LINKS, false);
    }

    @After public void close() {
        Prefs.set(Prefs.BIO_LINKS, false);
        screen.close();
    }

    @Test public void onlyExplicitMenuSelectionCreatesABrowsableIntent() {
        String body = bio.getText().toString();
        assertNull(ProfileCopy.linkMenu(bio, body));
        Prefs.set(Prefs.BIO_LINKS, true);
        PopupMenu options = ProfileCopy.linkMenu(bio, body);
        assertNotNull(options);
        assertEquals(2, options.getMenu().size());
        assertTrue(options.getMenu().getItem(1).getTitle().toString().contains("example.com"));
        assertNull(shadowOf(activity).getNextStartedActivity());
        assertTrue(options.getMenu().performIdentifierAction(2, 0));
        Intent opened = shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        assertTrue(opened.hasCategory(Intent.CATEGORY_BROWSABLE));
        assertEquals("https://example.com/art?sort=new", opened.getDataString());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test public void copyAndStaleRowsDoNotLaunchTheBrowser() {
        Prefs.set(Prefs.BIO_LINKS, true);
        String body = bio.getText().toString();
        PopupMenu options = ProfileCopy.linkMenu(bio, body);
        assertTrue(options.getMenu().performIdentifierAction(1, 0));
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals(body, clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        bio.setText("A different profile");
        assertFalse(options.getMenu().performIdentifierAction(2, 0));
        assertNull(ProfileCopy.linkMenu(bio, "Just a description"));
        bio.setText(body);
        Prefs.set(Prefs.BIO_LINKS, false);
        assertFalse(options.getMenu().performIdentifierAction(2, 0));
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test public void twoLinksToOneSiteHaveDifferentLabelsAndRetainTheirOwnAddresses() {
        Prefs.set(Prefs.BIO_LINKS, true);
        bio.setText("portfolio.example/shop portfolio.example/contacts");
        PopupMenu options = ProfileCopy.linkMenu(bio, bio.getText().toString());
        assertEquals(3, options.getMenu().size());
        assertNotEquals(options.getMenu().getItem(1).getTitle(), options.getMenu().getItem(2).getTitle());
        assertTrue(options.getMenu().performIdentifierAction(3, 0));
        assertEquals("https://portfolio.example/contacts", shadowOf(activity).getNextStartedActivity().getDataString());
    }
}
