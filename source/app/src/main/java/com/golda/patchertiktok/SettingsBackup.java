package com.golda.patchertiktok;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** An import is parsed and compared without writing anything. Only reviewed changes are applied. */
final class SettingsBackup {
    static final int LIMIT = 1 << 20;
    static final String OVERRIDES = "ab_lab_overrides";
    final Map<String, Object> changes;

    // Hold only affected keys while the settings activity is open. No rollback file on disk.
    private final Map<String, Object> previous;

    private SettingsBackup(Map<String, Object> changes, JSONObject current) {
        this.changes = Collections.unmodifiableMap(changes);
        Map<String, Object> old = new LinkedHashMap<>();
        for (String key : changes.keySet()) {
            Object value = current.opt(key);
            if (Prefs.AB_PINS.equals(key)) {
                Set<String> set = pins(value);
                value = set == null ? Collections.emptySet() : Collections.unmodifiableSet(set);
            } else if (OVERRIDES.equals(key)) {
                // The input snapshot can be reused by its caller. Do not retain its mutable object.
                JSONObject overrides = current.optJSONObject(key);
                Map<String, Object> frozen = new LinkedHashMap<>();
                if (overrides != null) {
                    for (Iterator<String> it = overrides.keys(); it.hasNext();) {
                        String flag = it.next();
                        frozen.put(flag, overrides.opt(flag));
                    }
                }
                value = new JSONObject(frozen);
            } else if (value instanceof Number) {
                if (Prefs.OLD_VIDEO_DAYS.equals(key) || Prefs.OLD_VIDEO_HOURS.equals(key)) value = ((Number) value).intValue();
                else value = ((Number) value).longValue();
            }
            if (value != null) old.put(key, value);
        }
        this.previous = Collections.unmodifiableMap(old);
    }

    private static boolean matches(JSONObject now, String key, Object expected) {
        Object current = now.opt(key);
        if (OVERRIDES.equals(key)) return expected instanceof JSONObject
                && sameOverrides(now.optJSONObject(key), (JSONObject) expected);
        if (Prefs.AB_PINS.equals(key)) return expected.equals(pins(current));
        if (expected instanceof Number && current instanceof Number)
            return ((Number) expected).longValue() == ((Number) current).longValue();
        return expected.equals(current);
    }

    boolean stillCurrent(JSONObject now) {
        for (Map.Entry<String, Object> e : previous.entrySet()) {
            if (!matches(now, e.getKey(), e.getValue())) return false;
        }
        return previous.size() == changes.size();
    }

    /** Undo is another reviewed import. A setting edited in the meantime belongs to the user.
     * Pins and A/B overrides are separate units: a later edit preserves that whole collection. */
    SettingsBackup undo(JSONObject now) {
        Map<String, Object> restore = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : previous.entrySet()) {
            String key = e.getKey();
            if (matches(now, key, changes.get(key))) restore.put(key, e.getValue());
        }
        return new SettingsBackup(restore, now);
    }

    static SettingsBackup parse(String text, JSONObject current) {
        if (text == null || text.isEmpty() || text.length() > LIMIT || text.indexOf('\0') >= 0) return null;
        try {
            String trimmed = text.trim();
            if (trimmed.startsWith("\uFEFF")) trimmed = trimmed.substring(1);
            JSONTokener tokens = new JSONTokener(trimmed);
            Object value = tokens.nextValue();
            if (!(value instanceof JSONObject) || tokens.nextClean() != 0) return null;
            JSONObject input = (JSONObject) value;
            if (!"TiktokPatchXposed".equals(input.opt("module"))) return null;
            if (input.has("version") && !Integer.valueOf(1).equals(input.opt("version"))) return null;
            if (!SettingsMigration.expand(input)) return null;
            // Backups before 4.4.3 used the same switch for stories and highlights.
            if (input.has(Prefs.GHOST_STORIES) && !input.has(Prefs.GHOST_HIGHLIGHTS)) {
                input.put(Prefs.GHOST_HIGHLIGHTS, input.opt(Prefs.GHOST_STORIES));
            }
            boolean recognized = false;
            Map<String, Object> changes = new LinkedHashMap<>();
            for (Iterator<String> it = input.keys(); it.hasNext();) {
                String key = it.next();
                if ("module".equals(key) || "version".equals(key)) continue;
                Object before = current.opt(key);
                Object after = input.opt(key);
                if (OVERRIDES.equals(key)) {
                    if (!(after instanceof JSONObject) || !AbLab.validOverrides((JSONObject) after)) return null;
                    recognized = true;
                    if (!sameOverrides(current.optJSONObject(key), (JSONObject) after)) changes.put(key, after);
                    continue;
                }
                // Compare against the export schema, never an arbitrary key from the settings file.
                if (before == null) continue;
                recognized = true;
                if (Prefs.AB_PINS.equals(key)) {
                    Set<String> pins = pins(after);
                    if (pins == null) return null;
                    if (!pins.equals(pins(before))) changes.put(key, Collections.unmodifiableSet(pins));
                    continue;
                }
                if (before instanceof Boolean) {
                    if (!(after instanceof Boolean)) return null;
                } else if (before instanceof String) {
                    if (!(after instanceof String)) return null;
                    if (Prefs.FEED_LANGUAGES.equals(key)) {
                        after = FeedLanguages.normalize((String) after);
                        if (after == null) return null;
                    } else if (Prefs.REGION.equals(key) || Prefs.FEED_REGION.equals(key)) {
                        String code = ((String) after).trim();
                        after = Regions.normalize(code);
                        if (!code.isEmpty() && "".equals(after)) return null;
                    }
                } else if (before instanceof Number) {
                    if (!(after instanceof Integer || after instanceof Long)) return null;
                    long number = ((Number) after).longValue();
                    if (number < 0) return null;
                    if (Prefs.HOLD_SPEED.equals(key) && !HoldSpeed.valid(number)) return null;
                    if (Prefs.OLD_VIDEO_HOURS.equals(key) || Prefs.OLD_VIDEO_DAYS.equals(key)) {
                        if (number > Integer.MAX_VALUE || number == 0 && Prefs.OLD_VIDEO_DAYS.equals(key)) return null;
                        after = (int) number;
                    } else {
                        after = number;
                    }
                    if (((Number) before).longValue() == number) continue;
                } else return null;
                if (!before.equals(after)) changes.put(key, after);
            }
            return recognized ? new SettingsBackup(changes, current) : null;
        } catch (JSONException | StackOverflowError malformed) {
            // A deeply nested or truncated document must not close the host app.
            return null;
        }
    }

    static boolean validPin(String key) {
        if (key == null || key.length() > 1024 || key.trim().isEmpty()) return false;
        for (int i = 0; i < key.length(); i++) if (Character.isISOControl(key.charAt(i))) return false;
        return true;
    }

    private static Set<String> pins(Object data) {
        if (!(data instanceof JSONArray)) return null;
        JSONArray array = (JSONArray) data;
        Set<String> pins = new TreeSet<>();
        for (int i = 0; i < array.length(); i++) {
            Object value = array.opt(i);
            if (!(value instanceof String) || !validPin((String) value)) return null;
            pins.add((String) value);
        }
        return pins;
    }

    private static boolean sameOverrides(JSONObject old, JSONObject values) {
        if (old == null) return values.length() == 0;
        if (old.length() != values.length()) return false;
        for (Iterator<String> it = values.keys(); it.hasNext();) {
            String key = it.next();
            if (!values.opt(key).equals(old.opt(key))) return false;
        }
        return true;
    }

    @SuppressWarnings("unchecked") // AB_PINS is parsed into an immutable Set<String> above.
    boolean write(SharedPreferences preferences) {
        if (preferences == null) return false;
        JSONObject overrides = (JSONObject) changes.get(OVERRIDES);
        if (overrides != null && !AbLab.validOverrides(overrides)) return false;
        SharedPreferences.Editor editor = preferences.edit();
        for (Map.Entry<String, Object> entry : changes.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (Prefs.AB_PINS.equals(key)) editor.putStringSet(key, (Set<String>) value);
            else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
        }
        if (!editor.commit()) return false;
        return overrides == null || AbLab.importOverrides(overrides);
    }
}
