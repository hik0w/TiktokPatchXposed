package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.widget.FrameLayout;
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
import java.util.concurrent.TimeUnit;

/** Test the options handed to Android. WindowManager composites the actual frames on a device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class SettingsTransitionUiTest {
    public static class Host extends Activity {
        Intent opened;
        Bundle options;
        int launches;
        boolean failLaunch;
        @Override public void startActivity(Intent intent) {
            startActivity(intent, null);
        }
        @Override public void startActivity(Intent intent, Bundle bundle) {
            if (failLaunch) throw new android.content.ActivityNotFoundException();
            opened = intent;
            options = bundle;
            launches++;
        }
    }

    private ActivityController<Host> lifecycle;
    private Host host;
    private FrameLayout menu;
    private LinearLayout row;

    @Before public void setup() throws Exception {
        Field debounce = SettingsEntry.class.getDeclaredField("lastOpen");
        debounce.setAccessible(true);
        debounce.setLong(null, 0);
        lifecycle = Robolectric.buildActivity(Host.class).setup();
        host = lifecycle.get();
        shadowOf(host.getSystemService(ActivityManager.class)).setIsLowRamDevice(false);
        shadowOf(host.getSystemService(PowerManager.class)).setIsPowerSaveMode(false);
        menu = new FrameLayout(host);
        row = new LinearLayout(host);
        TextView title = new TextView(host);
        title.setText("Настройки мода");
        row.addView(title);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(600, 112);
        lp.leftMargin = 24;
        lp.topMargin = 350;
        menu.addView(row, lp);
        host.setContentView(menu);
        settle();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS);
    }

    @After public void close() {
        lifecycle.close();
    }

    @Test public void verifyHostAnimationNamesBeforeUsingEitherPair() {
        class Table extends android.content.res.Resources {
            boolean wrongName, wrongKind;
            Table() {
                super(host.getAssets(), host.getResources().getDisplayMetrics(), host.getResources().getConfiguration());
            }
            @Override public String getResourceEntryName(int id) {
                switch (id) {
                    case 0x7f020209: return "kx";
                    case 0x7f02020c: return "l0";
                    case 0x7f020206: return "ku";
                    case 0x7f02020f: return wrongName ? "new_asset" : "l3";
                    default: throw new NotFoundException();
                }
            }
            @Override public String getResourceTypeName(int id) { return wrongKind ? "layout" : "anim"; }
        }
        Table table = new Table();
        assertTrue(SettingsTransition.supported(table));
        table.wrongName = true;
        assertFalse(SettingsTransition.supported(table));
        table.wrongName = false;
        table.wrongKind = true;
        assertFalse(SettingsTransition.supported(table));
        assertFalse(SettingsTransition.supported(host.getResources()));
    }

    @Test public void menuRowOpensOneFullScreenActivityEvenOnRapidTaps() {
        assertTrue(SettingsEntry.openFromProfile(row));
        assertFalse(SettingsEntry.openFromProfile(row));
        assertEquals(1, host.launches);
        assertNull(host.options);
        assertEquals(SettingsEntry.HOST_ACTIVITY, host.opened.getComponent().getClassName());
        assertTrue(host.opened.getBooleanExtra(ModSettingsActivity.EXTRA, false));
        assertEquals(0, host.opened.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        assertEquals(0, host.opened.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
        assertFalse(host.opened.hasExtra("com.golda.patchertiktok.FROM_PROFILE"));
    }

    @Test public void onlyTheCurrentProfileMenuMayBeDismissedAfterLaunch() {
        class MenuFragment {
            View view = menu;
            String tag = "page_setting";
            public View getView() { return view; }
            public String getHoxNodeTag() { return tag; }
        }
        class Pager extends FrameLayout {
            int position = 4;
            int scrolls;
            boolean wrongName;
            Pager() { super(host); }
            public Object getAdapter() { return this; }
            public int getCount() { return 5; }
            public int getCurrentItem() { return position; }
            @Override public android.content.res.Resources getResources() {
                if (getId() != 0x7f0100b5 && getId() != 0x810100b5) return super.getResources();
                return new android.content.res.Resources(host.getAssets(), host.getResources().getDisplayMetrics(),
                        host.getResources().getConfiguration()) {
                    @Override public String getResourceEntryName(int id) {
                        return wrongName ? "profile_tabs" : "viewpager";
                    }
                };
            }
            @Override public boolean performAccessibilityAction(int action, Bundle args) {
                assertEquals(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, action);
                scrolls++;
                position--;
                return true;
            }
        }
        Pager pager = new Pager();
        pager.setId(0x7f0100b5);
        host.setContentView(pager);
        pager.addView(menu);
        settle();
        MenuFragment owner = new MenuFragment();
        ProfileMenuEntry.dismissMenu(owner, row);
        owner.tag = "page_profile";
        ProfileMenuEntry.dismissMenu(owner, menu);
        owner.tag = "page_setting";
        pager.wrongName = true;
        ProfileMenuEntry.dismissMenu(owner, menu);
        pager.wrongName = false;
        pager.position = 0;
        ProfileMenuEntry.dismissMenu(owner, menu);
        assertEquals(0, pager.scrolls);
        pager.position = 4;
        ProfileMenuEntry.dismissMenu(owner, menu);
        assertEquals(1, pager.scrolls);
        assertEquals(3, pager.position);
        ProfileMenuEntry.dismissMenu(owner, menu);
        pager.position = 4;
        owner.view = new FrameLayout(host);
        ProfileMenuEntry.dismissMenu(owner, menu);
        owner.view = menu;
        // A package ID above 0x7f makes a valid Android resource ID negative.
        pager.setId(0x810100b5);
        ProfileMenuEntry.dismissMenu(owner, menu);
        assertEquals(2, pager.scrolls);
        pager.position = 4;
        pager.removeView(menu);
        ProfileMenuEntry.dismissMenu(owner, menu);
        assertEquals(2, pager.scrolls);
    }

    @Test public void scrollingTheRowDoesNotChangeTheWindowAnimation() {
        row.setTranslationY(-390);
        settle();
        SettingsEntry.openFromProfile(row);
        assertEquals(1, host.launches);
        assertNull(host.options);
        assertEquals(0, host.opened.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Test public void hiddenOrDetachedEntriesCannotLaunchAStaleWindow() {
        row.setVisibility(View.GONE);
        SettingsEntry.openFromProfile(row);
        row.setVisibility(View.VISIBLE);
        menu.removeView(row);
        SettingsEntry.openFromProfile(row);
        assertEquals(0, host.launches);
    }

    @Test public void actualSettingsWindowFillsTheContentAreaAndBackFinishesIt() {
        SettingsEntry.openFromProfile(row);
        try (ActivityController<ModSettingsActivity> screen =
                     Robolectric.buildActivity(ModSettingsActivity.class, host.opened)) {
            ModSettingsActivity settings = screen.get();
            settings.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
            screen.setup();
            settle();
            FrameLayout content = settings.findViewById(android.R.id.content);
            View root = content.getChildAt(0);
            assertTrue(root.isShown());
            assertTrue(root.getWidth() > 0 && root.getHeight() > 0);
            assertEquals(content.getWidth(), root.getWidth());
            assertEquals(content.getHeight(), root.getHeight());
            assertFalse(settings.isFinishing());
            settings.onBackPressed();
            settle();
            assertTrue(settings.isFinishing());
        }
    }

    @Test public void otherEntryPointsRetainTheirOwnTransition() {
        SettingsEntry.open(host);
        assertEquals(1, host.launches);
        assertNull(host.options);
        assertEquals(0, host.opened.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Test public void failedLaunchDoesNotDebounceAValidRetry() {
        host.failLaunch = true;
        try {
            SettingsEntry.openFromProfile(row);
            fail("Expected the failed start to reach the guarded click handler");
        } catch (android.content.ActivityNotFoundException expected) { }
        host.failLaunch = false;
        SettingsEntry.openFromProfile(row);
        assertEquals(1, host.launches);
        assertNull(host.options);
    }

    @Test public void unknownHostsKeepTheirWindowAnimationWhenDevicePolicyChanges() {
        shadowOf(host.getSystemService(ActivityManager.class)).setIsLowRamDevice(true);
        shadowOf(host.getSystemService(PowerManager.class)).setIsPowerSaveMode(true);
        SettingsEntry.openFromProfile(row);
        assertNull(host.options);
        assertEquals(0, host.opened.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
        assertTrue(host.opened.getBooleanExtra(ModSettingsActivity.EXTRA, false));
    }

    @Test public void bothEntrancesUseExactlyTheSameActivityFlagsAndOptions() {
        SettingsEntry.openFromProfile(row);
        Intent profile = host.opened;
        assertNull(host.options);
        shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
        SettingsEntry.open(host);
        assertEquals(2, host.launches);
        assertEquals(profile.getComponent(), host.opened.getComponent());
        assertEquals(profile.getFlags(), host.opened.getFlags());
        assertEquals(profile.getExtras().keySet(), host.opened.getExtras().keySet());
        assertNull(host.options);
    }
}
