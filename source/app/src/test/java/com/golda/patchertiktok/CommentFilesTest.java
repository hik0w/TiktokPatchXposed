package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class CommentFilesTest {
    private static CommentExport job() throws Exception {
        return new CommentExport(null, DownloadsPlus.info(null, "123"), false);
    }

    @Test public void keepsOrderUsesActualFilesAndMarksOnlyMissingAttachments() throws Exception {
        JSONObject root = new JSONObject("{'cid':'100','image_list':["
                + "{'origin_url':{'url_list':['http://cdn/insecure','https://cdn/orig'],'width':800},"
                + "'crop_url':{'url_list':['https://cdn/small'],'width':300,'height':240},"
                + "'live_photo':{'url_list':['https://cdn/video']}},"
                + "{'origin_url':{'url_list':['https://cdn/next']}},{}],'reply_count':1}");
        JSONObject reply = new JSONObject("{'cid':101,'text':'test','cmt_sticker_struct':"
                + "{'animated_url':{'url':{'url_list':['https://cdn/sticker']}}}}");
        reply.put("cmt_audio_struct", new JSONObject().put("content", "{\"video_list\":["
                + "{\"main_url\":\"https://cdn/voice\"}]}"));
        CommentExport job = job();
        StringWriter output = new StringWriter();
        CountDownLatch later = new CountDownLatch(2);
        List<String> urls = new CopyOnWriteArrayList<>();
        job.write(output, (parent, cursor) -> new JSONObject().put("status_code", 0).put("has_more", 0)
                .put("comments", new JSONArray().put(parent == null ? root : reply)), (file, url) -> {
            urls.add(url);
            if (url.endsWith("/orig")) throw new IOException("https://cdn/private");
            if (url.endsWith("/small")) {
                try { assertTrue(later.await(3, TimeUnit.SECONDS)); }
                catch (InterruptedException error) { throw new IOException(error); }
                return "100 (1).jpg";
            }
            later.countDown();
            if (url.endsWith("/video")) return file.name + ".mp4";
            if (url.endsWith("/voice")) return file.name + ".m4a";
            return file.name + ".webp";
        });
        assertFalse(urls.contains("http://cdn/insecure"));
        assertFalse(output.toString().contains("cdn"));
        JSONObject json = new JSONObject(output.toString());
        assertEquals(2, json.getInt("total_comments"));
        assertEquals("attachments incomplete", json.getString("partial_reason"));
        assertEquals(1, json.getInt("missing_attachments"));
        assertEquals(5, job.saved.get());
        JSONObject first = json.getJSONArray("comments").getJSONObject(0);
        JSONArray images = first.getJSONArray("images");
        assertEquals(2, images.length());
        assertEquals("images/100 (1).jpg", images.getJSONObject(0).getString("file"));
        assertEquals(300, images.getJSONObject(0).getInt("width"));
        assertEquals(240, images.getJSONObject(0).getInt("height"));
        assertEquals("images/100_1.webp", images.getJSONObject(1).getString("file"));
        assertEquals("videos/100.mp4", first.getJSONArray("videos").getJSONObject(0).getString("file"));
        JSONObject second = first.getJSONArray("replies").getJSONObject(0);
        assertEquals("images/101.webp", second.getJSONArray("images").getJSONObject(0).getString("file"));
        assertEquals("audio/101.m4a", second.getString("audio_file"));
    }

    @Test public void stoppingDuringMediaRetainsTheTextAndSkipsFallbackUrls() throws Exception {
        CommentExport job = job();
        StringWriter out = new StringWriter();
        job.write(out, (parent, cursor) -> new JSONObject("{'status_code':0,'has_more':0,'comments':["
                + "{'cid':1,'text':'keep','image_list':[{'origin_url':{'url_list':['https://cdn/1','https://cdn/2']}}]}]}"),
                (file, url) -> {
                    assertEquals("https://cdn/1", url);
                    job.stop();
                    throw new IOException("stopped");
                });
        JSONObject json = new JSONObject(out.toString());
        assertEquals("stopped", json.getString("partial_reason"));
        JSONObject root = json.getJSONArray("comments").getJSONObject(0);
        assertEquals("keep", root.getString("text"));
        assertFalse(root.has("images"));
        assertTrue(root.getBoolean("has_image"));
    }
}
