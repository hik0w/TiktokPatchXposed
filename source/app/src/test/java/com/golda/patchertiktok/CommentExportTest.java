package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.FilterWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class CommentExportTest {
    private static final String VIDEO = "7601015743739628822";

    static final class Post {
        String statsId;
        public String getAid() { return statsId; }
        public Post getAuthor() { return this; }
        public Post getStatistics() { return this; }
        public long getCommentCount() { return 12; }
        public String getUniqueId() { return "creator"; }
        public String getNickname() { return "Автор"; }
        public String getUid() { return "9007199254740993"; }
        public String getDesc() { return "Подпись\n\"😎\""; }
        public int getAwemeType() { return 0; }
    }

    private static CommentExport job() throws Exception {
        Post post = new Post();
        return new CommentExport(post, DownloadsPlus.info(post, VIDEO), false);
    }

    private static JSONObject export(CommentExport job, CommentPages.Source source) throws Exception {
        StringWriter out = new StringWriter();
        job.write(out, source, null);
        JSONObject result = new JSONObject(out.toString());
        assertEquals(result.has("partial_reason"), job.partial);
        assertEquals(result.getInt("total_comments"), job.total());
        assertEquals(job.total(), result.getInt("downloaded_items_total"));
        assertEquals(job.total(), result.getInt("top_level_comments") + result.getInt("downloaded_replies"));
        return result;
    }

    @Test public void matchesDownloaderAndResolvesFlatRepliesAcrossPagesWithoutMediaUrls() throws Exception {
        List<String> calls = new ArrayList<>();
        JSONObject result = export(job(), (parent, cursor) -> {
            calls.add(parent + "/" + cursor);
            if (parent == null && cursor == 0) return new JSONObject("{'status_code':0,'cursor':20,'has_more':1,"
                    + "'comments':[{'cid':'101','text':'Привет 🙂','create_time':1,'digg_count':53,"
                    + "'user':{'uid':'999','unique_id':'name','nickname':'Имя','avatar_thumb':'secret'},"
                    + "'stick_position':1,'is_author_digged':true,'image_list':[{'url':'secret'}],"
                    + "'reply_comment_total':3,'reply_comment':[{'cid':'202','text':'preview'}]}]}");
            if (parent == null) return new JSONObject("{'status_code':0,'cursor':40,'has_more':false,"
                    + "'comments':[{'cid':'101'},{'cid':'102','text':null,'user':null,"
                    + "'cmt_sticker_struct':{'animated_url':{'url':{'url_list':['secret']}}}}]}");
            if (cursor == 0) return new JSONObject("{'status_code':0,'cursor':7,'has_more':true,"
                    + "'comments':[{'cid':'202','text':'full','reply_to_reply_id':'0'},"
                    + "{'cid':'203','reply_to_reply_id':'204','reply_to_username':'stale'}]}");
            return new JSONObject("{'status_code':0,'cursor':8,'has_more':0,'comments':["
                    + "{'cid':'203'},{'cid':'204','user':{'unique_id':'target'}}]}");
        });
        assertEquals(Arrays.asList("null/0", "101/0", "101/7", "null/20"), calls);
        assertEquals("https://www.tiktok.com/@creator/video/" + VIDEO, result.getString("video_url"));
        assertEquals(VIDEO, result.getString("video_id"));
        assertEquals(new Post().getDesc(), result.getString("video_title"));
        assertEquals("9007199254740993", result.getJSONObject("video_author").getString("user_id"));
        assertEquals("Автор", result.getJSONObject("video_author").getString("nickname"));
        assertEquals(0, OffsetDateTime.parse(result.getString("downloaded_at")).getOffset().getTotalSeconds());
        assertEquals(20, result.getLong("resume_cursor"));
        assertEquals(2, result.getInt("top_level_comments"));
        assertEquals(3, result.getInt("downloaded_replies"));
        assertFalse(result.has("partial_reason"));
        assertFalse(result.toString().contains("secret"));

        JSONArray roots = result.getJSONArray("comments");
        JSONObject first = roots.getJSONObject(0);
        assertEquals("101", first.getString("id"));
        assertEquals("Привет 🙂", first.getString("text"));
        assertEquals("1970-01-01T00:00:01+00:00", first.getString("created_at"));
        assertEquals(53, first.getInt("likes"));
        assertEquals("Имя", first.getJSONObject("author").getString("nickname"));
        assertEquals("https://www.tiktok.com/@name", first.getJSONObject("author").getString("profile_url"));
        assertTrue(first.getBoolean("is_pinned"));
        assertTrue(first.getBoolean("author_digged"));
        assertTrue(first.getBoolean("has_image"));
        assertFalse(first.has("has_sticker"));
        assertEquals(3, first.getLong("reply_count"));
        JSONArray replies = first.getJSONArray("replies");
        assertEquals(3, replies.length());
        assertEquals("full", replies.getJSONObject(0).getString("text"));
        assertFalse(replies.getJSONObject(0).has("replied_to_id"));
        assertEquals("101", replies.getJSONObject(1).getString("parent_comment_id"));
        assertEquals("204", replies.getJSONObject(1).getString("replied_to_id"));
        assertEquals("target", replies.getJSONObject(1).getString("replied_to_username"));
        assertEquals("target", replies.getJSONObject(2).getJSONObject("author").getString("nickname"));
        assertEquals(0, replies.getJSONObject(1).getJSONArray("replies").length());
        JSONObject sticker = roots.getJSONObject(1);
        assertTrue(sticker.getBoolean("has_sticker"));
        assertEquals("", sticker.getString("text"));
        assertTrue(sticker.isNull("created_at"));
        assertFalse(sticker.getJSONObject("author").has("user_id"));
        assertTrue(sticker.getJSONObject("author").isNull("profile_url"));
    }

    @Test public void validEmptyPostIsDifferentFromRefusalOrMissingData() throws Exception {
        JSONObject empty = export(job(), (parent, cursor) ->
                new JSONObject("{'status_code':0,'total':0,'comments':null,'has_more':0}"));
        assertEquals(0, empty.getInt("total_comments"));
        assertFalse(empty.has("partial_reason"));
        for (String page : new String[]{"{}", "{'status_code':3,'comments':[]}", "{'status_code':0,'total':11}",
                "{'status_code':0,'total':11,'comments':[],'has_more':0}", "{'status_code':0,'comments':[{}]}"}) {
            assertThrows(IOException.class, () -> export(job(), (parent, cursor) -> new JSONObject(page)));
        }
        assertFalse(CommentRecord.validId("../secret"));
        assertFalse(CommentRecord.validId("0"));
    }

    @Test public void partialFileKeepsPreviewAndResumeCursorButNoPrivateErrorMessage() throws Exception {
        JSONObject result = export(job(), (parent, cursor) -> {
            if (parent != null) throw new IOException("private URL");
            if (cursor != 0) return new JSONObject("{'status_code':9}");
            return new JSONObject("{'status_code':0,'cursor':12,'has_more':1,'comments':["
                    + "{'cid':'1','reply_comment_total':4,'reply_comment':[{'cid':'2'}]}]}");
        });
        assertEquals(12, result.getLong("resume_cursor"));
        assertEquals(2, result.getInt("total_comments"));
        assertTrue(result.has("partial_reason"));
        assertTrue(result.getJSONArray("comments").getJSONObject(0).has("_replies_error"));
        assertFalse(result.toString().contains("private"));
    }

    @Test public void stoppingOrARepeatedCursorCannotLoopOrClaimCompletion() throws Exception {
        for (boolean cancel : new boolean[]{true, false}) {
            CommentExport job = job();
            List<Long> cursors = new ArrayList<>();
            JSONObject result = export(job, (parent, cursor) -> {
                cursors.add(cursor);
                assertTrue("Unexpected retry after stop or stalled cursor", cursors.size() <= 2);
                if (cursor == 8 && cancel) job.stop();
                return new JSONObject("{'status_code':0,'cursor':8,'has_more':1,'comments':[{'cid':'1'}]}");
            });
            assertEquals(Arrays.asList(0L, 8L), cursors);
            assertEquals(8, result.getLong("resume_cursor"));
            assertEquals(1, result.getInt("total_comments"));
            assertEquals(cancel ? "stopped" : "cursor stalled", result.getString("partial_reason"));
        }
    }

    @Test public void stopDuringRepliesIncludesCurrentThreadAndItsProgress() throws Exception {
        CommentExport job = job();
        JSONObject result = export(job, (parent, cursor) -> {
            if (parent == null) return new JSONObject("{'status_code':0,'has_more':0,'comments':["
                    + "{'cid':'1','reply_comment_total':4,'reply_comment':[{'cid':'2'}]}]}");
            assertEquals(2, job.total());
            assertEquals(1, job.roots);
            assertTrue(job.phase == CommentExport.Phase.REPLIES);
            job.stop();
            throw new InterruptedException();
        });
        assertEquals(2, result.getInt("total_comments"));
        assertEquals("stopped", result.getString("partial_reason"));
        assertEquals("stopped", result.getJSONArray("comments").getJSONObject(0).getString("_replies_error"));
    }

    @Test public void missingRepliesAreMarkedAndMalformedMetadataDoesNotDiscardOtherComments() throws Exception {
        Post post = new Post();
        CommentExport job = new CommentExport(post, DownloadsPlus.info(post, VIDEO), true);
        JSONObject result = export(job, (parent, cursor) -> parent != null
                ? new JSONObject("{'status_code':0,'comments':[],'has_more':0}")
                : new JSONObject("{'status_code':0,'has_more':0,'comments':["
                + "{'cid':'1','reply_comment_total':6,'create_time':9223372036854775807,"
                + "'cmt_sticker_struct':{'animated_url':{'url':{'url_list':[]}}}},{'cid':'2'}]}"));
        assertEquals("https://www.tiktok.com/@creator/photo/" + VIDEO, result.getString("video_url"));
        assertEquals(2, result.getInt("total_comments"));
        assertTrue(result.has("partial_reason"));
        JSONObject first = result.getJSONArray("comments").getJSONObject(0);
        assertTrue(first.has("_replies_error"));
        assertTrue(first.isNull("created_at"));
        assertFalse(first.has("has_sticker"));
    }

    @Test public void brokenPaginationCannotPretendToFinishOrLoopThroughDuplicates() throws Exception {
        for (boolean missing : new boolean[]{true, false}) {
            JSONObject result = export(job(), (parent, cursor) -> {
                assertTrue(cursor <= 3);
                JSONObject page = new JSONObject("{'status_code':0,'comments':[{'cid':'123'}]}");
                return missing ? page : page.put("has_more", true).put("cursor", cursor + 1);
            });
            assertEquals(1, result.getInt("total_comments"));
            assertEquals(missing ? "invalid pagination" : "no new comments", result.getString("partial_reason"));
        }
    }

    @Test public void supplementsPreviewsAndSkipsForeignOrInvalidComments() throws Exception {
        JSONObject result = export(job(), (parent, cursor) -> parent == null
                ? new JSONObject("{'status_code':0,'has_more':0,'comments':["
                + "{'cid':'1','user':{'unique_id':'top'},'reply_count':1,'reply_comment':[{'cid':'2'}]},"
                + "null,{'cid':'3','aweme_id':'999','text':'wrong post'},{'cid':'4','aweme_id':'" + VIDEO + "'}]}")
                : new JSONObject("{'status_code':0,'has_more':0,'comments':["
                + "{'cid':'2','text':'full text','reply_to_reply_id':'1'}]}"));
        assertEquals(2, result.getInt("top_level_comments"));
        assertEquals(1, result.getInt("downloaded_replies"));
        assertTrue(result.has("partial_reason"));
        assertFalse(result.toString().contains("wrong post"));
        JSONObject reply = result.getJSONArray("comments").getJSONObject(0).getJSONArray("replies").getJSONObject(0);
        assertEquals("full text", reply.getString("text"));
        assertEquals("top", reply.getString("replied_to_username"));
    }

    @Test public void failedRepliesDoNotLoseTheRestOfThePageOrBlockRecovery() throws Exception {
        List<String> requests = new CopyOnWriteArrayList<>();
        JSONObject result = export(job(), (parent, cursor) -> {
            if (parent == null) {
                JSONArray list = new JSONArray();
                for (int i = 1; i <= (cursor == 0 ? 8 : 1); i++)
                    list.put(new JSONObject().put("cid", cursor + i).put("reply_comment_total", 1));
                return new JSONObject().put("comments", list).put("status_code", 0)
                        .put("has_more", cursor == 0).put("cursor", 10);
            }
            requests.add(parent);
            if ("11".equals(parent)) return new JSONObject("{'status_code':0,'has_more':0,'comments':[{'cid':12}]}");
            throw new IOException("offline");
        });
        assertTrue(requests.contains("11"));
        assertTrue(requests.size() >= 4 && requests.size() <= 5);
        assertEquals(9, result.getInt("top_level_comments"));
        assertEquals(1, result.getInt("downloaded_replies"));
        assertEquals("replies incomplete for 8 comment(s)", result.getString("partial_reason"));
    }

    @Test public void progressIgnoresAnotherPostsStatsEvenWhenTheNumbersMatch() throws Exception {
        Post post = new Post();
        post.statsId = "9";
        CommentExport job = new CommentExport(post, DownloadsPlus.info(post, VIDEO), false);
        export(job, (parent, cursor) -> new JSONObject(
                "{'status_code':0,'total':12,'has_more':0,'comments':[{'cid':'1'}]}"));
        assertEquals(0, job.expectedTotal);
    }

    @Test public void progressUsesOnlyMatchingPostCountsAndIgnoresReplyPageTotals() throws Exception {
        CommentExport job = job();
        JSONObject result = export(job, (parent, cursor) -> {
            assertFalse(job.phase == CommentExport.Phase.SAVING);
            assertEquals(parent != null, job.phase == CommentExport.Phase.REPLIES);
            if (parent != null) {
                assertEquals(12, job.expectedTotal);
                assertEquals(1, job.roots);
                return new JSONObject("{'status_code':0,'total':1,'comments':[{'cid':'2'}],'has_more':0}");
            }
            if (cursor == 0) {
                assertEquals(0, job.expectedTotal);
                return new JSONObject("{'status_code':0,'total':12,'cursor':20,'has_more':1,"
                        + "'comments':[{'cid':'1','reply_comment_total':1}]}");
            }
            assertEquals(12, job.expectedTotal);
            assertEquals(2, job.total());
            return new JSONObject("{'status_code':0,'total':14,'has_more':0,'comments':[{'cid':'3'}]}");
        });
        assertEquals(CommentExport.Phase.SAVING, job.phase);
        assertEquals(0, job.expectedTotal);
        assertEquals(2, job.roots);
        assertEquals(3, result.getInt("downloaded_items_total"));
    }

    @Test public void writesEarlyThreadsBeforeRequestingEveryReplyListOnThePage() throws Exception {
        CommentExport job = job();
        StringWriter output = new StringWriter();
        job.write(output, (parent, cursor) -> {
            JSONArray items = new JSONArray();
            if (parent == null) {
                for (int i = 1; i <= 50; i++) items.put(new JSONObject().put("cid", i).put("reply_count", 1));
            } else {
                if ("50".equals(parent)) assertTrue(output.toString().contains("earliest reply"));
                items.put(new JSONObject().put("cid", "100" + parent)
                        .put("text", "1".equals(parent) ? "earliest reply" : parent));
            }
            return new JSONObject().put("status_code", 0).put("comments", items).put("has_more", 0);
        }, null);
        JSONObject result = new JSONObject(output.toString());
        assertEquals(100, result.getInt("total_comments"));
        JSONObject last = result.getJSONArray("comments").getJSONObject(49);
        assertEquals("50", last.getJSONArray("replies").getJSONObject(0).getString("text"));
    }

    @Test public void writeFailureCancelsOutstandingReplyRequests() throws Exception {
        CountDownLatch cancelled = new CountDownLatch(1);
        CommentPages.Source source = new CommentPages.Source() {
            @Override public JSONObject page(String parent, long cursor) throws Exception {
                if (parent == null) return new JSONObject("{'status_code':0,'has_more':0,'comments':["
                        + "{'cid':1,'reply_count':1,'text':'first'},{'cid':2,'reply_count':1},"
                        + "{'cid':3,'reply_count':1},{'cid':4,'reply_count':1},{'cid':5,'reply_count':1}]}");
                if ("3".equals(parent) || "4".equals(parent)) cancelled.await(3, TimeUnit.SECONDS);
                return new JSONObject("{'status_code':0,'has_more':0,'comments':[{'cid':" + parent + "0}]}");
            }

            @Override public void cancel() { cancelled.countDown(); }
        };
        FilterWriter full = new FilterWriter(new StringWriter()) {
            @Override public void write(String text, int offset, int length) throws IOException {
                if (text.contains("first")) throw new IOException("full");
            }
        };
        assertThrows(IOException.class, () -> job().write(full, source, null));
        assertEquals(0, cancelled.getCount());
    }

    @Test public void parallelThreadsFinishOutOfOrderButKeepTheirOriginalParentsAndOrder() throws Exception {
        CountDownLatch second = new CountDownLatch(1);
        JSONObject result = export(job(), (parent, cursor) -> {
            if (parent == null) return new JSONObject("{'status_code':0,'has_more':0,'comments':["
                    + "{'cid':1,'reply_count':1},{'cid':2,'reply_count':1}]}");
            if ("1".equals(parent)) assertTrue(second.await(3, TimeUnit.SECONDS));
            else second.countDown();
            return new JSONObject("{'status_code':0,'has_more':0,'comments':["
                    + "{'cid':" + parent + "0,'reply_id':" + parent + "}]}");
        });
        JSONArray threads = result.getJSONArray("comments");
        for (int i = 0; i < 2; i++) {
            JSONObject root = threads.getJSONObject(i);
            assertEquals(Integer.toString(i + 1), root.getString("id"));
            assertEquals((i + 1) + "0", root.getJSONArray("replies").getJSONObject(0).getString("id"));
        }
    }
}
