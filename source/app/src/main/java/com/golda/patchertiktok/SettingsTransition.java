package com.golda.patchertiktok;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;

/** Use TikTok's own pair of slides for the settings screen, including the return to Profile. */
final class SettingsTransition {
    // Measured via WindowManager on 48.2.4. The same four animation resources exist on 48.1.3.
    private static final int OPEN_IN = 0x7f020209, OPEN_OUT = 0x7f02020c;
    private static final int CLOSE_IN = 0x7f020206, CLOSE_OUT = 0x7f02020f;

    private SettingsTransition() { }

    static void open(Context host) {
        boolean dark = (host.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        Intent intent = new Intent().setClassName(host.getPackageName(), SettingsEntry.HOST_ACTIVITY)
                .putExtra(ModSettingsActivity.EXTRA, true)
                .putExtra(ModSettingsActivity.EXTRA_DARK, dark);
        if (!(host instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        host.startActivity(intent);
    }

    private static boolean matches(Resources resources, int id, String expected) {
        return "anim".equals(resources.getResourceTypeName(id))
                && expected.equals(resources.getResourceEntryName(id));
    }

    // Use a complete, verified set. A changed resource table must fall back to the host window.
    static boolean supported(Resources resources) {
        try {
            return matches(resources, OPEN_IN, "kx") && matches(resources, OPEN_OUT, "l0")
                    && matches(resources, CLOSE_IN, "ku") && matches(resources, CLOSE_OUT, "l3");
        } catch (RuntimeException missing) {
            return false;
        }
    }

    @SuppressWarnings("deprecation") // Match the host's per-launch transition on older Android too.
    static void apply(Activity activity, boolean opening) {
        if (!supported(activity.getResources())) return;
        try {
            activity.overridePendingTransition(opening ? OPEN_IN : CLOSE_IN, opening ? OPEN_OUT : CLOSE_OUT);
        } catch (RuntimeException ignored) {
            // The navigation itself already succeeded. Never retry a launch for an animation.
        }
    }
}
