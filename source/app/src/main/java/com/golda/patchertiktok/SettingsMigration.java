package com.golda.patchertiktok;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

/** Split old switches without changing an explicit choice made in a newer version. */
final class SettingsMigration {
    private SettingsMigration() { }

    static boolean validAction(Object value) {
        return "like".equals(value) || "comments".equals(value) || "none".equals(value);
    }

    private static String action(boolean disabled) {
        return disabled ? "none" : "like";
    }

    /** Keep the original keys available if the user switches back to their older module. */
    static void upgrade(SharedPreferences prefs) {
        SharedPreferences.Editor edit = null;
        if (prefs.contains(Prefs.EXTRA_FEATURES)) {
            boolean previous = false;
            for (String key : Prefs.EXTRA_GROUPS) {
                if (prefs.contains(key)) continue;
                if (edit == null) {
                    edit = prefs.edit();
                    previous = legacySwitch(prefs, Prefs.EXTRA_FEATURES);
                }
                edit.putBoolean(key, previous);
            }
        }
        if (!prefs.contains(Prefs.DOUBLE_TAP_ACTION) && prefs.contains(Prefs.NO_DOUBLE_TAP_LIKE)) {
            if (edit == null) edit = prefs.edit();
            edit.putString(Prefs.DOUBLE_TAP_ACTION, action(legacySwitch(prefs, Prefs.NO_DOUBLE_TAP_LIKE)));
        }
        // apply updates the in-memory values synchronously before Prefs reads them.
        if (edit != null) edit.apply();
    }

    private static boolean legacySwitch(SharedPreferences prefs, String key) {
        try {
            return prefs.getBoolean(key, false);
        } catch (ClassCastException corrupt) {
            // A damaged old value must not turn a gesture into an unintended like.
            return Prefs.NO_DOUBLE_TAP_LIKE.equals(key);
        }
    }

    static String readAction(SharedPreferences prefs) {
        try {
            String value = prefs.getString(Prefs.DOUBLE_TAP_ACTION, "like");
            return validAction(value) ? value : "none";
        } catch (ClassCastException corrupt) {
            return "none";
        }
    }

    /** Accept the original document format and keep the import all-or-nothing. */
    static JSONObject backup(String text) {
        if (text == null || text.length() > (1 << 20) || text.indexOf('\0') >= 0) return null;
        try {
            String trimmed = text.trim();
            if (trimmed.startsWith("\uFEFF")) trimmed = trimmed.substring(1);
            org.json.JSONTokener tokens = new org.json.JSONTokener(trimmed);
            Object value = tokens.nextValue();
            if (!(value instanceof JSONObject) || tokens.nextClean() != 0) return null;
            JSONObject input = (JSONObject) value;
            if (!"TiktokPatchXposed".equals(input.opt("module"))) return null;
            if (input.has("version") && !Integer.valueOf(1).equals(input.opt("version"))) return null;
            // Before 4.4.3 the story switch also controlled highlights.
            if (input.has(Prefs.GHOST_STORIES) && !input.has(Prefs.GHOST_HIGHLIGHTS)) {
                input.put(Prefs.GHOST_HIGHLIGHTS, input.opt(Prefs.GHOST_STORIES));
            }
            return expand(input) ? input : null;
        } catch (JSONException | StackOverflowError malformed) {
            return null;
        }
    }

    /** Expand old switches before applying a backup. Keep explicitly supplied new values. */
    private static boolean expand(JSONObject input) throws JSONException {
        if (input.has(Prefs.EXTRA_FEATURES)) {
            Object value = input.remove(Prefs.EXTRA_FEATURES);
            if (!(value instanceof Boolean)) return false;
            for (String key : Prefs.EXTRA_GROUPS) {
                if (!input.has(key)) input.put(key, value);
            }
        }
        if (input.has(Prefs.NO_DOUBLE_TAP_LIKE)) {
            Object disabled = input.remove(Prefs.NO_DOUBLE_TAP_LIKE);
            if (!(disabled instanceof Boolean)) return false;
            if (!input.has(Prefs.DOUBLE_TAP_ACTION)) {
                input.put(Prefs.DOUBLE_TAP_ACTION, action((Boolean) disabled));
            }
        }
        return !input.has(Prefs.DOUBLE_TAP_ACTION) || validAction(input.opt(Prefs.DOUBLE_TAP_ACTION));
    }
}
