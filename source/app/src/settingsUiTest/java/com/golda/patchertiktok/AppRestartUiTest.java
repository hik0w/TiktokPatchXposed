package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36})
@LooperMode(LooperMode.Mode.PAUSED)
public class AppRestartUiTest {
    public static class Host extends Activity {
        RuntimeException failure;
        Intent launch;
        @Override public void startActivity(Intent intent) {
            if (failure != null) throw failure;
            launch = intent;
        }
    }

    @Test public void deniedOrMissingRestartTargetDoesNotScheduleExit() {
        try (ActivityController<Host> lifecycle = Robolectric.buildActivity(Host.class).setup()) {
            Host host = lifecycle.get();
            AtomicInteger exits = new AtomicInteger();
            for (RuntimeException error : new RuntimeException[]{new ActivityNotFoundException(), new SecurityException()}) {
                host.failure = error;
                assertFalse(AppRestart.launch(host, exits::incrementAndGet));
                shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
                assertEquals(0, exits.get());
                assertNull(host.launch);
                assertFalse(host.isFinishing());
            }
        }
    }

    @Test public void successfulLaunchSchedulesOneExitAfterStartingTheTrampoline() {
        try (ActivityController<Host> lifecycle = Robolectric.buildActivity(Host.class).setup()) {
            Host host = lifecycle.get();
            AtomicInteger exits = new AtomicInteger();
            assertTrue(AppRestart.launch(host, exits::incrementAndGet));
            assertEquals(AppRestart.HOST, host.launch.getComponent().getClassName());
            assertTrue(host.launch.getBooleanExtra(AppRestart.EXTRA, false));
            shadowOf(Looper.getMainLooper()).idleFor(149, TimeUnit.MILLISECONDS);
            assertEquals(0, exits.get());
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            assertEquals(1, exits.get());
        }
    }
}
