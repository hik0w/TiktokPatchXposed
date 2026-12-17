package com.golda.patchertiktok;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Storage, live observation, TikTok ConfigItem catalogue discovery, JSON object conversion and
 * 3-crash holdback for user-configured A/B experiment flags ("Developer settings (A/B)").
 *
 * Overrides are stored as "T:value" where T is one of Z (bool), I (int), J (long), F (float),
 * D (double), S (string) or O (JSON object). Non-main sources use a key prefix ("live:").
 */
final class AbLab {
    static final String FILE = "tiktokpatchxposed_ab_lab";
    static final String LIVE_PREFIX = "live:";
    private static final String REGISTRY_FINGERPRINT = "long_press_speed_up_enable";
    private static final String REGISTRY_FALLBACK = "feed_support_3x_speed";
    private static final String CONFIG_ITEM = "com.bytedance.ies.abmock.ConfigItem";
    private static final int SEEN_CAP = 20_000;
    private static final int JSON_VALUE_CAP = 6_000;

    private static final String HOLDBACK_FILE = "patcher-ablab-launches";
    private static final int SHORT_LAUNCHES = 3;
    private static final long STABLE_MS = 15_000L;

    private static volatile SharedPreferences store;
    private static volatile Map<String, String> snapshot = Collections.emptyMap();
    private static final ConcurrentHashMap<String, String> SEEN = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Object[]> PARSED_OBJECTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, WeakReference<Object>> OBSERVED_OBJECTS = new ConcurrentHashMap<>();

    private static volatile Class<?> registryClass;
    private static volatile Map<String, String> catalogue;
    private static volatile ClassLoader appLoader;

    private static volatile Object gsonInstance;
    private static volatile Method gsonToJson;
    private static volatile Method gsonFromJson;
    private static volatile boolean gsonChecked;

    private static volatile File holdbackFile;
    private static volatile boolean heldBack;
    private static volatile boolean retried;

    private AbLab() { }

    /** Loads saved overrides and checks the 3-crash holdback before A/B hooks run. */
    static synchronized void init(Context context) {
        if (context == null) return;
        if (store == null) {
            store = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            reloadSnapshot();
        }
        appLoader = context.getClassLoader();
        if (Prefs.on(Prefs.AB_LAB) && !snapshot.isEmpty() && holdbackFile == null) {
            enterHoldback(context.getCacheDir());
        }
    }

    /** Finds TikTok's ConfigItem registry class while Discovery is open during startup. */
    static void prepareRegistry(ClassLoader loader) {
        appLoader = loader;
        if (registryClass != null) return;
        Class<?> found = findRegistry(loader, REGISTRY_FINGERPRINT);
        if (found == null) found = findRegistry(loader, REGISTRY_FALLBACK);
        if (found != null) {
            registryClass = found;
            RuntimeLog.log("A/B lab: registry " + found.getName());
        } else {
            RuntimeLog.log("A/B lab: registry not found");
        }
    }

    private static Class<?> findRegistry(ClassLoader loader, String literal) {
        for (String name : Discovery.classesUsing(literal)) {
            Class<?> candidate = Hooks.findClass(name, loader);
            if (candidate == null) continue;
            for (Field field : Reflect.fields(candidate)) {
                if (Modifier.isStatic(field.getModifiers()) && Map.class.isAssignableFrom(field.getType())) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** Called once TikTok has survived startup: resets the A/B lab crash counter. */
    static void started() {
        if (holdbackFile == null || heldBack) return;
        new Handler(Looper.getMainLooper()).postDelayed(
                Safe.run("A/B lab holdback", () -> saveHoldback(0, System.currentTimeMillis())), STABLE_MS);
    }

    static boolean heldBack() { return heldBack && !retried; }

    /** Clears the 3-crash holdback so custom overrides apply again on the next launch. */
    static void applyAgain() {
        if (!heldBack()) return;
        clearHoldback();
        Prefs.notifyExternalChange();
    }

    private static void clearHoldback() {
        retried = true;
        heldBack = false;
        saveHoldback(0, System.currentTimeMillis());
    }

    static boolean active() {
        return Prefs.on(Prefs.AB_LAB) && !heldBack();
    }

    /** Returns the raw override value (without "T:" prefix) if active and matching type. */
    static String overrideValue(String key, char expectedType) {
        if (key == null || !active()) return null;
        String raw = snapshot.get(key);
        if (raw == null || raw.length() < 2 || raw.charAt(1) != ':') return null;
        char stored = raw.charAt(0);
        if (stored == expectedType) return raw.substring(2);
        // Allow numeric/boolean coercion between bool and int/long flags.
        if ((expectedType == 'Z' || expectedType == 'I' || expectedType == 'J')
                && (stored == 'Z' || stored == 'I' || stored == 'J')) {
            return raw.substring(2);
        }
        if ((expectedType == 'F' || expectedType == 'D')
                && (stored == 'I' || stored == 'J' || stored == 'F' || stored == 'D')) {
            return raw.substring(2);
        }
        return null;
    }

    /** Returns any active override string without type restriction (used for generic Object getters). */
    static String rawOverride(String key) {
        if (key == null || !active()) return null;
        return snapshot.get(key);
    }

    /** Records a live flag read by TikTok, keeping allocation near zero on repeat reads. */
    static void observe(String key, char type, String value) {
        if (key == null || value == null) return;
        String current = SEEN.get(key);
        if (current != null && current.length() == value.length() + 2
                && current.charAt(0) == type && current.endsWith(value)) {
            return;
        }
        if (current != null || SEEN.size() < SEEN_CAP) {
            SEEN.put(key, type + ":" + value);
        }
    }

    /** Records a live POJO/JSON flag once per object instance to avoid repeated Gson serialization. */
    static void observeObject(String key, Object value) {
        if (key == null || value == null) return;
        WeakReference<Object> prev = OBSERVED_OBJECTS.get(key);
        if (prev != null && prev.get() == value) return;
        OBSERVED_OBJECTS.put(key, new WeakReference<>(value));
        String json = toJson(value);
        if (json == null) return;
        if (json.length() > JSON_VALUE_CAP) json = json.substring(0, JSON_VALUE_CAP);
        observe(key, 'O', json);
    }

    /** Parses a JSON override back into TikTok's target POJO class, cached per (key, json, class). */
    static Object parseObject(String key, String json, Class<?> targetClass) {
        if (key == null || json == null || targetClass == null) return null;
        Object[] cached = PARSED_OBJECTS.get(key);
        if (cached != null && json.equals(cached[0]) && cached[1] != null && targetClass.isInstance(cached[1])) {
            return cached[1];
        }
        Object parsed = fromJson(json, targetClass);
        PARSED_OBJECTS.put(key, new Object[]{json, parsed});
        return parsed;
    }

    /** Full static catalogue of TikTok's ConfigItem registry ("key" -> "T:defaultValue"). Lazy-loaded once. */
    static synchronized Map<String, String> catalogue() {
        if (catalogue != null) return catalogue;
        TreeMap<String, String> result = new TreeMap<>();
        Class<?> reg = registryClass;
        if (reg == null) {
            catalogue = result;
            return result;
        }
        try {
            // Force <clinit> so TikTok populates its static ConfigItem maps.
            Class.forName(reg.getName(), true, reg.getClassLoader());
            Field typeField = null;
            Field defaultField = null;
            for (Field field : reg.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || !Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Object mapObj = field.get(null);
                if (!(mapObj instanceof Map<?, ?>)) continue;
                for (Map.Entry<?, ?> entry : new ArrayList<>(((Map<?, ?>) mapObj).entrySet())) {
                    if (!(entry.getKey() instanceof String) || entry.getValue() == null) continue;
                    Object item = entry.getValue();
                    if (!CONFIG_ITEM.equals(item.getClass().getName())) continue;
                    if (typeField == null || typeField.getDeclaringClass() != item.getClass()) {
                        typeField = item.getClass().getField("type");
                        defaultField = item.getClass().getField("defaultValue");
                    }
                    Object typeObj = typeField.get(item);
                    Object defObj = defaultField.get(item);
                    char code = typeCode(typeObj == null ? "" : typeObj.toString());
                    result.put((String) entry.getKey(), code + ":" + (defObj == null ? "null" : String.valueOf(defObj)));
                }
            }
            RuntimeLog.log("A/B lab: loaded " + result.size() + " flags from " + reg.getName());
        } catch (Throwable error) {
            RuntimeLog.log("A/B lab: catalogue failed: " + error);
        }
        catalogue = result;
        return result;
    }

    static char typeCode(String configType) {
        if (configType == null) return 'O';
        switch (configType) {
            case "BOOLEAN": return 'Z';
            case "INT": return 'I';
            case "LONG": return 'J';
            case "FLOAT": return 'F';
            case "DOUBLE": return 'D';
            case "STRING": return 'S';
            default: return 'O';
        }
    }

    static char typeOf(String typed) {
        return typed != null && typed.length() >= 2 && typed.charAt(1) == ':' ? typed.charAt(0) : 'S';
    }

    static String valueOf(String typed) {
        return typed != null && typed.length() >= 2 && typed.charAt(1) == ':' ? typed.substring(2) : (typed == null ? "" : typed);
    }

    /** Writers publish immutable maps. A search can keep one without copying it on every tap. */
    static Map<String, String> overrides() { return snapshot; }

    static String overrideOf(String key) { return key == null ? null : snapshot.get(key); }

    static Map<String, String> seen() { return new HashMap<>(SEEN); }

    static String seenOf(String key) {
        return key == null ? null : SEEN.get(key);
    }

    static int overrideCount() { return snapshot.size(); }

    static int seenCount() { return SEEN.size(); }

    static void set(String key, char type, String value) {
        if (key == null || key.trim().isEmpty()) return;
        String stored = type + ":" + (value == null ? "" : value);
        SharedPreferences prefs = store;
        if (prefs != null) prefs.edit().putString(key, stored).apply();
        Map<String, String> next = new HashMap<>(snapshot);
        next.put(key, stored);
        snapshot = Collections.unmodifiableMap(next);
        PARSED_OBJECTS.remove(key);
        Prefs.notifyExternalChange();
    }

    static void clear(String key) {
        if (key == null) return;
        SharedPreferences prefs = store;
        if (prefs != null) prefs.edit().remove(key).apply();
        Map<String, String> next = new HashMap<>(snapshot);
        next.remove(key);
        snapshot = Collections.unmodifiableMap(next);
        PARSED_OBJECTS.remove(key);
        Prefs.notifyExternalChange();
    }

    static void clearAll() {
        SharedPreferences prefs = store;
        if (prefs != null) prefs.edit().clear().apply();
        snapshot = Collections.emptyMap();
        PARSED_OBJECTS.clear();
        clearHoldback();
        Prefs.notifyExternalChange();
    }

    static JSONObject exportOverrides() {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, String> entry : new TreeMap<>(snapshot).entrySet()) {
            try {
                out.put(entry.getKey(), entry.getValue());
            } catch (JSONException ignored) { }
        }
        return out;
    }

    static String validateValue(char kind, String value) {
        try {
            if (kind == 'Z') {
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)
                        && !"1".equals(value) && !"0".equals(value)) return "Boolean";
            } else if (kind == 'I') Integer.parseInt(value);
            else if (kind == 'J') Long.parseLong(value);
            else if (kind == 'F' && !Float.isFinite(Float.parseFloat(value))) return "Float";
            else if (kind == 'D' && !Double.isFinite(Double.parseDouble(value))) return "Double";
            else if (kind == 'O') AbLabForm.parseJson(value);
            return null;
        } catch (Exception | StackOverflowError error) {
            return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        }
    }

    static boolean validOverrides(JSONObject values) {
        if (values == null) return false;
        for (Iterator<String> it = values.keys(); it.hasNext();) {
            String key = it.next();
            Object value = values.opt(key);
            if (key.trim().isEmpty() || !(value instanceof String)) return false;
            String text = (String) value;
            if (text.length() < 2 || text.charAt(1) != ':' || "ZIJFDSO".indexOf(text.charAt(0)) < 0) return false;
            if (validateValue(text.charAt(0), text.substring(2)) != null) return false;
        }
        return true;
    }

    static boolean importOverrides(JSONObject json) {
        if (!validOverrides(json)) return false;
        SharedPreferences prefs = store;
        SharedPreferences.Editor editor = prefs != null ? prefs.edit().clear() : null;
        Map<String, String> next = new HashMap<>();
        Iterator<String> keys = json.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            String val = (String) json.opt(key);
            next.put(key, val);
            if (editor != null) editor.putString(key, val);
        }
        boolean saved = editor == null || editor.commit();
        snapshot = Collections.unmodifiableMap(next);
        PARSED_OBJECTS.clear();
        return saved;
    }

    /** Full diagnostic export of overrides, live read values and catalogue as JSON. */
    static String exportAllJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("module", "TiktokPatchXposed");
            root.put("overrides", exportOverrides());
            JSONObject seenJson = new JSONObject();
            for (Map.Entry<String, String> entry : new TreeMap<>(SEEN).entrySet()) {
                seenJson.put(entry.getKey(), entry.getValue());
            }
            root.put("read", seenJson);
            JSONObject catJson = new JSONObject();
            for (Map.Entry<String, String> entry : catalogue().entrySet()) {
                catJson.put(entry.getKey(), entry.getValue());
            }
            root.put("catalogue", catJson);
            return root.toString(2);
        } catch (JSONException error) {
            return root.toString();
        }
    }

    /** Compact fingerprint included in Prefs.snapshot() so changing any flag triggers the Restart bar. */
    static String snapshot() {
        Map<String, String> values = snapshot;
        if (values.isEmpty()) return "";
        StringBuilder out = new StringBuilder(heldBack() ? "paused" : "active");
        for (Map.Entry<String, String> entry : new TreeMap<>(values).entrySet()) {
            // Flag values can contain separators or even the text of another key.
            out.append(entry.getKey().length()).append(':').append(entry.getKey())
                    .append(entry.getValue().length()).append(':').append(entry.getValue());
        }
        return out.toString();
    }

    /** Summary lines for BugReport so issues always show custom A/B overrides. */
    static String reportText() {
        if (!Prefs.on(Prefs.AB_LAB) && snapshot.isEmpty()) return "(off)";
        StringBuilder out = new StringBuilder();
        out.append("enabled=").append(Prefs.on(Prefs.AB_LAB))
                .append(", heldBack=").append(heldBack())
                .append(", count=").append(snapshot.size()).append('\n');
        for (Map.Entry<String, String> entry : new TreeMap<>(snapshot).entrySet()) {
            String val = entry.getValue();
            if (val.length() > 160) val = val.substring(0, 160) + "…";
            out.append(entry.getKey()).append(" = ").append(val).append('\n');
        }
        return out.toString().trim();
    }

    private static void reloadSnapshot() {
        SharedPreferences prefs = store;
        if (prefs == null) {
            snapshot = Collections.emptyMap();
            return;
        }
        Map<String, String> map = new HashMap<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (entry.getKey() != null && entry.getValue() instanceof String) {
                map.put(entry.getKey(), (String) entry.getValue());
            }
        }
        snapshot = Collections.unmodifiableMap(map);
    }

    // --- 3-crash holdback (isolated from full module SafeMode) ---

    static boolean evaluateHoldback(String saved, long nowMs) {
        int count = parseHoldbackCount(saved, nowMs);
        return count >= SHORT_LAUNCHES;
    }

    static int parseHoldbackCount(String saved, long nowMs) {
        return SafeMode.recentLaunches(saved, nowMs);
    }

    /** A settings restart is not a crash, but must never clear an existing holdback. */
    static void plannedRestart() {
        if (!heldBack()) saveHoldback(0, System.currentTimeMillis());
    }

    private static void enterHoldback(File cacheDir) {
        if (cacheDir == null) return;
        holdbackFile = new File(cacheDir, HOLDBACK_FILE);
        long now = System.currentTimeMillis();
        String saved = null;
        try {
            if (holdbackFile.isFile() && holdbackFile.length() <= 64) {
                saved = new String(Files.readAllBytes(holdbackFile.toPath()), StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) { }
        int count = parseHoldbackCount(saved, now);
        heldBack = count >= SHORT_LAUNCHES;
        if (heldBack) {
            RuntimeLog.log("A/B lab: custom flags held back after " + count + " short launches");
        } else {
            saveHoldback(count + 1, now);
        }
    }

    private static void saveHoldback(int count, long time) {
        File target = holdbackFile;
        if (target == null) return;
        try (FileWriter out = new FileWriter(target, false)) {
            out.write(count + " " + time);
        } catch (Throwable ignored) { }
    }

    // --- Gson bridge using TikTok's own com.google.gson.Gson ---

    private static synchronized void initGson() {
        if (gsonChecked) return;
        gsonChecked = true;
        try {
            ClassLoader loader = appLoader != null ? appLoader : AbLab.class.getClassLoader();
            Class<?> gsonClass = Class.forName("com.google.gson.Gson", false, loader);
            gsonInstance = gsonClass.getDeclaredConstructor().newInstance();
            // Method names on Gson are obfuscated in TikTok; match by exact signature so it survives updates.
            for (Method method : Reflect.publicMethods(gsonClass)) {
                if (Modifier.isStatic(method.getModifiers())) continue;
                Class<?>[] p = method.getParameterTypes();
                if (gsonToJson == null && p.length == 1 && p[0] == Object.class && method.getReturnType() == String.class) {
                    gsonToJson = method;
                } else if (gsonFromJson == null && p.length == 2 && p[0] == String.class && p[1] == Class.class
                        && method.getReturnType() == Object.class) {
                    gsonFromJson = method;
                }
            }
            if (gsonToJson == null || gsonFromJson == null) {
                RuntimeLog.log("A/B lab: Gson methods missing (to=" + gsonToJson + ", from=" + gsonFromJson + ")");
            } else {
                RuntimeLog.log("A/B lab: Gson ready (" + gsonToJson.getName() + "/" + gsonFromJson.getName() + ")");
            }
        } catch (Throwable error) {
            RuntimeLog.log("A/B lab: Gson unavailable: " + error.getClass().getSimpleName());
        }
    }

    static String toJson(Object value) {
        if (value == null) return null;
        if (value instanceof JSONObject || value instanceof String) return value.toString();
        initGson();
        if (gsonInstance == null || gsonToJson == null) return null;
        try {
            Object out = gsonToJson.invoke(gsonInstance, value);
            return out instanceof String ? (String) out : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Object fromJson(String json, Class<?> targetClass) {
        if (json == null || targetClass == null) return null;
        if (targetClass == String.class) return json;
        if (targetClass == JSONObject.class) {
            try {
                return new JSONObject(json);
            } catch (Throwable ignored) {
                return null;
            }
        }
        initGson();
        if (gsonInstance == null || gsonFromJson == null) return null;
        try {
            return gsonFromJson.invoke(gsonInstance, json, targetClass);
        } catch (Throwable error) {
            RuntimeLog.log("A/B lab: JSON parse failed for " + targetClass.getSimpleName() + ": " + error.getMessage());
            return null;
        }
    }

    /** Formats a built-in AbOverrides value into the same "T:value" form for display. */
    static String typed(Object value) {
        if (value instanceof Boolean) return "Z:" + value;
        if (value instanceof Long) return "J:" + value;
        if (value instanceof Integer) return "I:" + value;
        if (value instanceof Float) return "F:" + value;
        if (value instanceof Double) return "D:" + value;
        return "S:" + value;
    }

    /** Test hook: resets in-memory state cleanly between unit tests. */
    static void resetForTest() {
        store = null;
        snapshot = Collections.emptyMap();
        SEEN.clear();
        PARSED_OBJECTS.clear();
        OBSERVED_OBJECTS.clear();
        catalogue = null;
        registryClass = null;
        holdbackFile = null;
        heldBack = false;
        retried = false;
    }
}
