package com.golda.patchertiktok;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.JsonReader;
import android.util.JsonToken;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Turns a JSONObject A/B flag into an interactive form (toggles, numeric inputs, text inputs,
 * comma-separated lists and nested sections) styled with our module's monochrome palette.
 */
final class AbLabForm {
    private interface Reader {
        Object read() throws Exception;
    }

    private final Context context;
    private final Palette palette;
    private final Reader rootReader;
    final View view;

    private AbLabForm(Context context, Palette palette, JSONObject object) {
        this.context = context;
        this.palette = palette;
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        this.rootReader = buildObject(container, object, 0);
        this.view = container;
    }

    /** Returns a form when {@code json} is a valid JSONObject, or null otherwise. */
    static AbLabForm of(Context context, Palette palette, String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            Object parsed = parseJson(json.trim());
            if (parsed instanceof JSONObject) return new AbLabForm(context, palette, (JSONObject) parsed);
        } catch (Throwable ignored) { }
        return null;
    }

    static Object parseJson(String text) throws org.json.JSONException {
        // JSONTokener accepts unquoted strings and comments. Validate exactly one JSON
        // value first. The surrounding array lets Android's reader accept scalar roots.
        try (JsonReader reader = new JsonReader(new StringReader("[" + text + "]"))) {
            reader.beginArray();
            if (!reader.hasNext()) throw new org.json.JSONException("JSON");
            reader.skipValue();
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new org.json.JSONException("JSON");
        } catch (IOException | IllegalStateException malformed) {
            throw new org.json.JSONException("JSON");
        }
        JSONTokener parser = new JSONTokener(text);
        Object value = parser.nextValue();
        if (parser.nextClean() != 0) throw new org.json.JSONException("JSON");
        return value;
    }

    /** Serializes the current form values back to compact JSON, or returns null on validation error. */
    String toJson(StringBuilder errorOut) {
        try {
            return String.valueOf(rootReader.read());
        } catch (Throwable error) {
            if (errorOut != null) errorOut.append(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            return null;
        }
    }

    private Reader buildObject(LinearLayout parent, JSONObject object, int depth) {
        List<String> keys = new ArrayList<>();
        List<Reader> readers = new ArrayList<>();
        Iterator<String> it = object.keys();
        while (it.hasNext()) {
            String key = it.next();
            keys.add(key);
            readers.add(buildField(parent, key, object.opt(key), depth));
        }
        return () -> {
            JSONObject out = new JSONObject();
            for (int i = 0; i < keys.size(); i++) out.put(keys.get(i), readers.get(i).read());
            return out;
        };
    }

    private Reader buildField(LinearLayout parent, String key, Object value, int depth) {
        if (value instanceof Boolean) return buildToggle(parent, key, (Boolean) value, depth);
        if (value instanceof Number) return buildNumber(parent, key, (Number) value, depth);
        if (value instanceof String) {
            EditText input = buildInput(parent, key, (String) value, InputType.TYPE_CLASS_TEXT, depth, false);
            return () -> input.getText().toString();
        }
        if (value instanceof JSONObject) {
            parent.addView(label(key, depth, true));
            return buildObject(parent, (JSONObject) value, depth + 1);
        }
        if (value instanceof JSONArray && isPlainArray((JSONArray) value)) {
            return buildList(parent, key, (JSONArray) value, depth);
        }
        EditText raw = buildInput(parent, key, value == null || value == JSONObject.NULL ? "null" : String.valueOf(value),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, depth, true);
        return () -> {
            String trimmed = raw.getText().toString().trim();
            if (trimmed.isEmpty() || "null".equals(trimmed)) return JSONObject.NULL;
            return parseJson(trimmed);
        };
    }

    private Reader buildToggle(LinearLayout parent, String key, boolean initial, int depth) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12) * depth, dp(8), 0, dp(8));
        row.setMinimumHeight(dp(48));
        row.setContentDescription(key);
        TextView title = new TextView(context);
        title.setText(key);
        title.setTextColor(palette.textPrimary);
        title.setTextSize(14);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Toggle toggle = new Toggle(context, palette);
        toggle.setChecked(initial, false);
        row.addView(toggle);
        toggle.bind(row);
        row.setOnClickListener(Safe.click("ab form", v -> toggle.setChecked(!toggle.checked(), true)));
        parent.addView(row);
        return toggle::checked;
    }

    private Reader buildNumber(LinearLayout parent, String key, Number initial, int depth) {
        boolean whole = isWhole(initial);
        int inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                | (whole ? 0 : InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText input = buildInput(parent, key, plainNumber(initial), inputType, depth, false);
        return () -> parseNumber(input.getText().toString().trim(), whole, key);
    }

    private Reader buildList(LinearLayout parent, String key, JSONArray array, int depth) {
        StringBuilder joined = new StringBuilder();
        char itemType = array.length() == 0 ? '?' : 'S';
        boolean whole = true;
        for (int i = 0; i < array.length(); i++) {
            Object item = array.opt(i);
            if (i > 0) joined.append(", ");
            if (item instanceof Number) {
                whole &= isWhole((Number) item);
                joined.append(plainNumber((Number) item));
                itemType = 'N';
            } else {
                if (item instanceof Boolean) itemType = 'Z';
                joined.append(item);
            }
        }
        char finalType = itemType;
        boolean finalWhole = whole;
        EditText input = buildInput(parent, key + " (a, b, c)", joined.toString(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, depth, false);
        return () -> {
            JSONArray out = new JSONArray();
            String trimmed = input.getText().toString().trim();
            if (!trimmed.isEmpty()) {
                for (String part : trimmed.split(",", -1)) {
                    String item = part.trim();
                    if (item.isEmpty()) throw new IllegalArgumentException(key);
                    if (finalType == 'N') out.put(parseNumber(item, finalWhole, key));
                    else if (finalType == 'Z') {
                        if (!"true".equalsIgnoreCase(item) && !"false".equalsIgnoreCase(item))
                            throw new IllegalArgumentException(key);
                        out.put(Boolean.parseBoolean(item));
                    }
                    else if (finalType == '?' && item.matches("-?\\d+")) out.put(Long.parseLong(item));
                    else out.put(item);
                }
            }
            return out;
        };
    }

    private EditText buildInput(LinearLayout parent, String key, String value, int inputType, int depth, boolean mono) {
        parent.addView(label(key, depth, false));
        EditText input = new EditText(context);
        input.setText(value);
        input.setTextColor(palette.textPrimary);
        input.setHintTextColor(palette.textSecondary);
        input.setTextSize(mono ? 12 : 14);
        input.setInputType(inputType);
        if (mono) {
            input.setTypeface(Typeface.MONOSPACE);
            input.setMaxLines(6);
        } else {
            input.setSingleLine(false);
            input.setMaxLines(3);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(palette.background);
        bg.setStroke(dp(1), palette.hairline);
        input.setBackground(bg);
        input.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.leftMargin = dp(12) * depth;
        params.topMargin = dp(4);
        parent.addView(input, params);
        return input;
    }

    private TextView label(String text, int depth, boolean section) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(section ? palette.textPrimary : palette.textSecondary);
        view.setTextSize(section ? 13 : 12);
        if (section) view.setTypeface(Fonts.semibold(context));
        view.setPadding(dp(12) * depth, dp(section ? 14 : 10), 0, 0);
        return view;
    }

    /** Comma-separated fields are safe only if round-tripping cannot change an element. */
    private static boolean isPlainArray(JSONArray array) {
        Class<?> type = null;
        for (int i = 0; i < array.length(); i++) {
            Object item = array.opt(i);
            if (item instanceof String) {
                String s = (String) item;
                if (s.isEmpty() || !s.equals(s.trim()) || s.indexOf(',') >= 0 || s.indexOf('\n') >= 0
                        || s.indexOf('\r') >= 0) return false;
            } else if (!(item instanceof Boolean) && !(item instanceof Number)) return false;
            // Keep mixed number classes in their original JSON, too. A large long cannot
            // safely pass through a decimal input just because a neighbour is a double.
            if (type != null && item.getClass() != type) return false;
            type = item.getClass();
        }
        return true;
    }

    private static boolean isWhole(Number number) {
        if (number instanceof Integer || number instanceof Long) return true;
        double d = number.doubleValue();
        return d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 9e15 && !String.valueOf(number).contains("E");
    }

    private static String plainNumber(Number number) {
        if (number instanceof Integer || number instanceof Long) return String.valueOf(number);
        String s = String.valueOf(number);
        return s.endsWith(".0") && !s.contains("E") ? s.substring(0, s.length() - 2) : s;
    }

    private static Object parseNumber(String text, boolean whole, String field) {
        try {
            if (!whole) {
                double number = Double.parseDouble(text);
                if (!Double.isFinite(number)) throw new NumberFormatException();
                return number;
            }
            long value = Long.parseLong(text);
            return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE ? (int) value : value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(field + ": " + text);
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
