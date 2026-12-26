package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class CommentRecordTest {
    @Test public void photoAndAnimatedStickerShareImageNumberingAndKeepTheirOwnFallbackSizes() throws Exception {
        JSONObject raw = new JSONObject("{'cid':'9007199254740993','image_list':[{'origin_url':{'width':800,"
                + "'url_list':['https://cdn/a.webp','https://cdn/b.jpeg','https://cdn/b.jpeg']},"
                + "'crop_url':{'width':320,'url_list':['https://cdn/small']},"
                + "'live_photo':{'url_list':['https://cdn/motion']}}],"
                + "'cmt_sticker_struct':{'animated_url':{'mid_resolution_url':{'url_list':['https://cdn/mid']}},"
                + "'static_url':{'high_resolution_url':{'url_list':['https://cdn/static']}}}}");
        CommentRecord item = new CommentRecord(raw, "3", true);
        assertEquals(3, item.files.size());
        CommentAttachment photo = item.files.get(0);
        assertEquals("9007199254740993", photo.name);
        assertEquals("https://cdn/b.jpeg", photo.variants.get(0).url);
        assertEquals(800, photo.variants.get(1).width);
        assertEquals(320, photo.variants.get(2).width);
        assertEquals("videos", item.files.get(1).folder);
        CommentAttachment sticker = item.files.get(2);
        assertEquals("9007199254740993_1", sticker.name);
        assertEquals("https://cdn/mid", sticker.variants.get(0).url);
        assertEquals("https://cdn/static", sticker.variants.get(1).url);

        CommentRecord text = new CommentRecord(raw, "3", false);
        assertTrue(text.files.isEmpty());
        assertTrue(text.json.getBoolean("has_image"));
        assertTrue(text.json.getBoolean("has_sticker"));
        assertTrue(text.json.getBoolean("has_video"));
        assertFalse(text.json.toString().contains("cdn"));
    }

    @Test public void malformedVoiceMetadataKeepsTheCommentAndNeverFollowsALinkedPost() throws Exception {
        JSONObject audio = new JSONObject().put("content", "unavailable");
        JSONObject raw = new JSONObject("{'cid':123,'text':'ok','alias_aweme':{'video':{}},"
                + "'comment_post_item_ids':['100']}").put("cmt_audio_struct", audio);
        CommentRecord broken = new CommentRecord(raw, null, true);
        assertEquals("ok", broken.json.getString("text"));
        assertTrue(broken.json.getBoolean("has_audio"));
        assertFalse(broken.json.has("has_video"));
        assertTrue(broken.files.get(0).variants.isEmpty());
        audio.put("content", "{\"video_list\":[{\"main_url\":\"https://cdn/main\",\"backup_url\":\"https://cdn/alt\"}]}");
        CommentRecord voice = new CommentRecord(raw, null, true);
        assertEquals("https://cdn/alt", voice.files.get(0).variants.get(1).url);
        assertFalse(voice.json.toString().contains("cdn"));
    }
}
