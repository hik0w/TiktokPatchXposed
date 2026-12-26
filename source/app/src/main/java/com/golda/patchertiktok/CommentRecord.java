package com.golda.patchertiktok;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only the fields in json are written to disk. CDN addresses expire and stay in memory. */
final class CommentRecord {
    static final String SITE = "https://www.tiktok.com/";
    static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,19}");

    final String id;
    final JSONObject json;
    final List<CommentAttachment> files;

    CommentRecord(JSONObject raw, String parent, boolean media) throws JSONException {
        id = text(raw, "cid");
        if (!validId(id)) throw new IllegalArgumentException("Invalid comment ID");
        JSONObject user = raw.optJSONObject("user");
        long seconds = raw.optLong("create_time");
        json = new JSONObject()
                .put("id", id).put("text", text(raw, "text"))
                .put("author", author(text(user, "uid"), text(user, "unique_id"), text(user, "nickname")))
                .put("likes", raw.optLong("digg_count"))
                .put("created_at", seconds > 0 && seconds <= 253402300799L
                        ? UTC.format(Instant.ofEpochSecond(seconds)) : JSONObject.NULL)
                .put("reply_count", raw.optLong("reply_comment_total", raw.optLong("reply_count")))
                .put("replies", new JSONArray());
        if (raw.optInt("stick_position") > 0 || flag(raw, "author_pin")) json.put("is_pinned", true);
        if (flag(raw, "is_author_digged")) json.put("author_digged", true);
        if (parent != null) json.put("parent_comment_id", parent);
        String target = text(raw, "reply_to_reply_id");
        if (validId(target)) json.put("replied_to_id", target);
        files = media ? new ArrayList<>() : Collections.emptyList();
        attachments(raw, media);
    }

    private void attachments(JSONObject raw, boolean media) throws JSONException {
        JSONArray images = raw.optJSONArray("image_list");
        int count = images == null ? 0 : images.length();
        if (count > 0) json.put("has_image", true);
        for (int i = 0; i < count; i++) {
            JSONObject image = images.optJSONObject(i);
            if (image == null) continue;
            if (media) files.add(CommentAttachment.photo(id, i, image));
            JSONObject video = image.optJSONObject("live_photo");
            if (video != null && video.length() > 0) {
                json.put("has_video", true);
                if (media) files.add(CommentAttachment.video(id, i, video));
            }
        }
        JSONObject sticker = raw.optJSONObject("cmt_sticker_struct");
        if (sticker != null) {
            CommentAttachment file = CommentAttachment.sticker(id, count, sticker);
            if (!file.variants.isEmpty()) {
                json.put("has_sticker", true);
                if (media) files.add(file);
            }
        }
        JSONObject audio = raw.optJSONObject("cmt_audio_struct");
        if (audio != null && audio.length() > 0) {
            json.put("has_audio", true);
            if (media) files.add(CommentAttachment.audio(id, audio));
        }
    }

    static JSONObject author(String id, String username, String nickname) throws JSONException {
        JSONObject author = new JSONObject().put("username", username)
                .put("nickname", nickname.isEmpty() ? username : nickname)
                .put("profile_url", username.isEmpty() ? JSONObject.NULL : SITE + "@" + username);
        if (id != null && !id.isEmpty()) author.put("user_id", id);
        return author;
    }

    static boolean validId(String value) {
        return value != null && ID.matcher(value).matches();
    }

    static String text(JSONObject object, String key) {
        Object value = object == null ? null : object.opt(key);
        return value instanceof String || value instanceof Number || value instanceof Boolean ? value.toString() : "";
    }

    static boolean flag(JSONObject object, String key) {
        return object.optBoolean(key) || object.optInt(key) == 1;
    }
}
