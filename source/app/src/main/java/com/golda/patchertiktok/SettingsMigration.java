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
        // Preserve the opt-in from Preview. Never infer a preferred language from a SIM country.
        if (!prefs.contains(Prefs.FILTER_LANGUAGE) && prefs.contains(Prefs.HIDE_SPOOF_REGION)) {
            if (edit == null) edit = prefs.edit();
            edit.putBoolean(Prefs.FILTER_LANGUAGE, legacySwitch(prefs, Prefs.HIDE_SPOOF_REGION));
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

    /** Expand before comparing with the live export. A partial backup touches only keys it names. */
    static boolean expand(JSONObject input) throws JSONException {
        if (input.has(Prefs.EXTRA_FEATURES)) {
            Object value = input.remove(Prefs.EXTRA_FEATURES);
            if (!(value instanceof Boolean)) return false;
            for (String key : Prefs.EXTRA_GROUPS) {
                if (!input.has(key)) input.put(key, value);
            }
        }
        if (input.has(Prefs.HIDE_SPOOF_REGION)) {
            Object old = input.remove(Prefs.HIDE_SPOOF_REGION);
            if (!(old instanceof Boolean)) return false;
            if (!input.has(Prefs.FILTER_LANGUAGE)) input.put(Prefs.FILTER_LANGUAGE, old);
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
