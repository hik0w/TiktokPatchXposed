package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class CommentApiTest {
    public interface Factory { Common create(Class<?> type); }
    public interface Common { Call doGet(String path, Map<String, String> query); }
    public interface Call {
        Result execute() throws IOException;
        default void cancel() { }
    }

    private static Common client;

    public static final class Owner {
        public static final Factory renamed = type -> client;
    }

    public static final class Raw {
        public final List<String> headers = Collections.singletonList("Retry-After: 120");
    }

    public static final class Result {
        public final Object data;
        public final Raw raw = new Raw();
        private final int code;

        Result(int code, String body) {
            this.code = code;
            data = body;
        }

        public int status() { return code; }
    }

    private static final String EMPTY = "{\"status_code\":0,\"has_more\":0,\"comments\":[]}";

    private static CommentExport job() throws Exception {
        CommentExportTest.Post post = new CommentExportTest.Post();
        return new CommentExport(post, DownloadsPlus.info(post, "123"), false);
    }

    @Test public void oversizedPageRetriesTheSameCursorAndKeepsTheWorkingSize() throws Exception {
        List<String> calls = new ArrayList<>();
        client = (path, query) -> () -> {
            assertEquals("/aweme/v2/comment/list/", path);
            assertEquals("123", query.get("aweme_id"));
            assertEquals("9007199254740993", query.get("author_id"));
            calls.add(query.get("cursor") + "/" + query.get("count"));
            return calls.size() == 1 ? new Result(400, null) : new Result(200, EMPTY);
        };
        CommentApi api = new CommentApi(job(), Owner.class, Common.class);
        api.page(null, 73);
        api.page(null, 91);
        assertEquals(Arrays.asList("73/50", "73/20", "91/20"), calls);
    }

    @Test public void noRetriesAfterAccessDenialOrLongServerCooldown() throws Exception {
        for (int code : new int[]{401, 403, 429}) {
            AtomicInteger requests = new AtomicInteger();
            client = (path, query) -> () -> {
                requests.incrementAndGet();
                return new Result(code, null);
            };
            CommentApi api = new CommentApi(job(), Owner.class, Common.class);
            assertThrows(IOException.class, () -> api.page(null, 0));
            if (code == 429) assertThrows(IOException.class, () -> api.page("9", 0));
            assertEquals(1, requests.get());
        }
    }

    @Test public void stopCancelsInFlightReplyAndPublishesTheReceivedRoot() throws Exception {
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        client = (path, query) -> {
            if (!query.containsKey("comment_id")) return () -> new Result(200,
                    "{\"status_code\":0,\"has_more\":0,\"comments\":[{\"cid\":\"17\",\"reply_count\":1}]}");
            assertEquals("/aweme/v1/comment/list/reply/", path);
            assertEquals("123", query.get("item_id"));
            assertEquals("17", query.get("comment_id"));
            assertEquals("20", query.get("count"));
            return new Call() {
                @Override public Result execute() throws IOException {
                    reading.countDown();
                    try { assertTrue(cancelled.await(3, TimeUnit.SECONDS)); }
                    catch (InterruptedException error) { throw new IOException(error); }
                    throw new IOException("cancelled");
                }

                @Override public void cancel() { cancelled.countDown(); }
            };
        };
        CommentExport job = job();
        StringWriter output = new StringWriter();
        FutureTask<Void> task = new FutureTask<>(() -> {
            job.write(output, new CommentApi(job, Owner.class, Common.class), null);
            return null;
        });
        new Thread(task).start();
        assertTrue(reading.await(3, TimeUnit.SECONDS));
        job.stop();
        task.get(3, TimeUnit.SECONDS);
        assertTrue(job.partial);
        assertEquals(1, job.total());
        assertEquals(0, cancelled.getCount());
    }
}
