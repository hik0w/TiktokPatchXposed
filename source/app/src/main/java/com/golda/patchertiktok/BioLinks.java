package com.golda.patchertiktok;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only evaluated after an explicit long press. Never treat a link inside another URI as a target. */
final class BioLinks {
    private static final Pattern WORD = Pattern.compile("[^\\s\\p{Z}<>\"«»“”]+");
    private static final int LIMIT = 6;
    private BioLinks() { }

    static List<String> find(String text) {
        if (text == null || text.isEmpty() || text.length() > 8192) return Collections.emptyList();
        List<String> found = new ArrayList<>();
        Matcher words = WORD.matcher(text);
        while (found.size() < LIMIT && words.find()) {
            String word = words.group();
            if (word.length() > 2048 || word.indexOf('.') < 1) continue;
            int start = 0, end = word.length();
            while (start < end && "([{‘'".indexOf(word.charAt(start)) >= 0) start++;
            while (end > start && ".,;!?…。！？’'".indexOf(word.charAt(end - 1)) >= 0) end--;
            if (start >= end) continue;
            for (int i = start - 1; i >= 0 && end > start; i--) {
                int open = "([{".indexOf(word.charAt(i));
                if (open >= 0 && ")]}".charAt(open) == word.charAt(end - 1)) end--;
            }
            if (start >= end) continue;
            String value = word.substring(start, end);
            if (!value.regionMatches(true, 0, "https://", 0, 8)
                    && !value.regionMatches(true, 0, "http://", 0, 7)) value = "https://" + value;
            String label = label(value);
            if (label != null && !found.contains(value)) found.add(value);
        }
        return found;
    }

    /** Return the actual DNS host, never a nickname, user-info field or text supplied by a span. */
    static String label(String value) {
        if (value == null || !ExternalLinks.isExternalUrl(value)) return null;
        try {
            URI uri = new URI(value);
            if (uri.getRawUserInfo() != null || uri.getPort() == 0 || uri.getRawAuthority().endsWith(":")) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            int dot = host.lastIndexOf('.');
            if (dot <= 0 || host.length() - dot < 3 || host.length() > 253) return null;
            if (host.charAt(dot + 1) < 'a' || host.charAt(dot + 1) > 'z') return null;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT) return null;
            }
            return uri.getPort() < 0 ? host : host + ":" + uri.getPort();
        } catch (URISyntaxException invalid) { return null; }
    }
}
