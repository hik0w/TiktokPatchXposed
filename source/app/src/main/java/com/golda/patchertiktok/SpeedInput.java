package com.golda.patchertiktok;

import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** The editor always keeps the original module's space-separated, dot-decimal storage format. */
final class SpeedInput {
    private static final List<Float> PRESETS = Arrays.asList(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f);
    private final TreeSet<Float> selected = new TreeSet<>();
    private final boolean nativeThree;
    private boolean nativeMenu;
    final List<Float> options = new ArrayList<>();

    SpeedInput(String stored, boolean nativeThree) {
        this.nativeThree = nativeThree;
        if (stored == null || stored.trim().isEmpty()) reset();
        else {
            // In an existing backup "1,2" means two options, regardless of the current locale.
            selected.addAll(PlaybackSpeed.parseSpeeds(stored));
            rebuild();
        }
    }

    private void rebuild() {
        TreeSet<Float> all = new TreeSet<>(PRESETS);
        all.addAll(selected);
        options.clear();
        options.addAll(all);
    }

    void reset() {
        selected.clear();
        selected.addAll(PlaybackSpeed.parseSpeeds(""));
        if (nativeThree) selected.add(3f);
        nativeMenu = true;
        rebuild();
    }

    boolean isNative() { return nativeMenu; }
    boolean checked(float value) { return selected.contains(value); }

    /** Keep custom rows in place until the sheet closes so a tap can always be undone. */
    boolean toggle(float value) {
        if (selected.contains(value)) {
            if (selected.size() == 1) return false;
            selected.remove(value);
        } else {
            if (!options.contains(value)) return false;
            selected.add(value);
        }
        nativeMenu = false;
        return true;
    }

    boolean add(float value) {
        if (!Float.isFinite(value) || value < 0.25f || value > 3f || !selected.add(value)) return false;
        nativeMenu = false;
        if (!options.contains(value)) {
            options.add(value);
            java.util.Collections.sort(options);
        }
        return true;
    }

    String stored() {
        if (nativeMenu) return "";
        StringBuilder text = new StringBuilder();
        for (float value : selected) {
            if (text.length() > 0) text.append(' ');
            text.append(number(value));
        }
        return text.toString();
    }

    private static String number(float value) {
        return value % 1 == 0 ? Integer.toString((int) value) : Float.toString(value);
    }

    /** Only the new single-value input treats a comma as a decimal sign. Never clamp a typo. */
    static float single(String typed) {
        if (typed == null || typed.length() > 32) return Float.NaN;
        String token = typed.trim();
        if (token.endsWith("×") || token.endsWith("x") || token.endsWith("X")) {
            token = token.substring(0, token.length() - 1).trim();
        }
        StringBuilder number = new StringBuilder(token.length());
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            int digit = Character.digit(c, 10);
            if (digit >= 0) number.append((char) ('0' + digit));
            else if (c == '.' || c == ',' || c == '٫' || c == '．' || c == '，') number.append('.');
            else return Float.NaN;
        }
        try {
            float value = Float.parseFloat(number.toString());
            return value >= 0.25f && value <= 3f ? value : Float.NaN;
        } catch (NumberFormatException ignored) {
            return Float.NaN;
        }
    }

    static String label(float value, Locale locale) {
        return localize(number(value), locale) + "×";
    }

    static String localize(String text, Locale locale) {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(locale);
        char zero = symbols.getZeroDigit(), point = symbols.getDecimalSeparator();
        if (zero == '0' && point == '.') return text;
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') out.append((char) (zero + c - '0'));
            else out.append(c == '.' ? point : c);
        }
        return out.toString();
    }
}
