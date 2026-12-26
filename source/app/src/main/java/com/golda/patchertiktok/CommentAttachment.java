package com.golda.patchertiktok;

import com.golda.patchertiktok.DownloadFormat.Kind;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A single file with ordered alternate sources, which can have different resolutions. */
final class CommentAttachment {
    static final class Variant {
        final String url;
        final int width;
        final int height;

        Variant(String url, JSONObject size) {
            this.url = url;
            width = size == null ? 0 : size.optInt("width");
            height = size == null ? 0 : size.optInt("height");
        }
    }

    final Kind kind;
    final String folder;
    final String name;
    final List<Variant> variants = new ArrayList<>();

    private CommentAttachment(Kind kind, String id, int index) {
        this.kind = kind;
        folder = kind == Kind.PHOTO ? "images" : kind == Kind.VIDEO ? "videos" : "audio";
        name = index == 0 ? id : id + "_" + index;
    }

    static CommentAttachment photo(String id, int index, JSONObject image) {
        CommentAttachment file = new CommentAttachment(Kind.PHOTO, id, index);
        file.urls(image.optJSONObject("origin_url"), true);
        file.urls(image.optJSONObject("crop_url"), true);
        return file;
    }

    static CommentAttachment video(String id, int index, JSONObject live) {
        CommentAttachment file = new CommentAttachment(Kind.VIDEO, id, index);
        file.urls(live, false);
        return file;
    }

    static CommentAttachment sticker(String id, int index, JSONObject sticker) {
        CommentAttachment file = new CommentAttachment(Kind.PHOTO, id, index);
        for (String type : new String[]{"animated_url", "static_url"}) {
            JSONObject group = sticker.optJSONObject(type);
            if (group == null) continue;
            for (String key : new String[]{"high_resolution_url", "url", "mid_resolution_url",
                    "low_resolution_url", "thumbnail"}) {
                file.urls(group.optJSONObject(key), false);
            }
        }
        return file;
    }

    static CommentAttachment audio(String id, JSONObject audio) {
        CommentAttachment file = new CommentAttachment(Kind.AUDIO, id, 0);
        // 47.6.3 embeds a second JSON document in the voice comment.
        try {
            JSONObject model = new JSONObject(CommentRecord.text(audio, "content"));
            JSONArray tracks = model.optJSONArray("video_list");
            if (tracks == null) return file;
            for (int i = 0; i < tracks.length(); i++) {
                JSONObject track = tracks.optJSONObject(i);
                file.add(CommentRecord.text(track, "main_url"), null);
                file.add(CommentRecord.text(track, "backup_url"), null);
            }
        } catch (JSONException ignored) { }
        return file;
    }

    private void urls(JSONObject model, boolean preferJpeg) {
        JSONArray list = model == null ? null : model.optJSONArray("url_list");
        if (list == null) return;
        for (int i = 0; i < list.length(); i++) {
            Object value = list.opt(i);
            if (value instanceof String && preferJpeg && ((String) value).contains(".jpeg")) add((String) value, model);
        }
        for (int i = 0; i < list.length(); i++) {
            Object value = list.opt(i);
            if (value instanceof String) add((String) value, model);
        }
    }

    private void add(String url, JSONObject model) {
        if (url.isEmpty()) return;
        for (Variant variant : variants) if (variant.url.equals(url)) return;
        variants.add(new Variant(url, model));
    }
}
