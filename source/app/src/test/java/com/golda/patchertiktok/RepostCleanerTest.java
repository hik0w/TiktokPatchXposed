package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** No TikTok classes, account or network. Only a complete, stable snapshot can be confirmed. */
public class RepostCleanerTest {
    private static final class Post {
        final String id;
        Post(String id) { this.id = id; }
        public String getAid() { return id; }
    }

    private static final class Reply {
        Object status_code = 0, hasMore, repostList;
        Reply(boolean more, String... ids) {
            hasMore = more;
            List<Post> items = new ArrayList<>();
            for (String id : ids) items.add(new Post(id));
            repostList = items;
        }
    }

    private RepostCleaner.Batch count(RepostCleaner.PageSource source) throws Exception {
        return RepostCleaner.collect("alice", () -> "alice", 7, source, () -> true, n -> { }, 0);
    }

    @Test public void paginatedCountIsDeduplicatedAndBoundToTheOriginalAccount() throws Exception {
        List<Integer> totals = new ArrayList<>();
        List<Long> offsets = new ArrayList<>();
        RepostCleaner.Batch result = RepostCleaner.collect("a", () -> "a", 9, offset -> {
            offsets.add(offset);
            return offset == 0 ? new Reply(true, "1", "2") : new Reply(false, "2", "3");
        }, () -> true, totals::add, 0);
        assertEquals(Arrays.asList(0L, 20L), offsets);
        assertEquals(Arrays.asList(2, 3), totals);
        assertEquals(3, result.items.size());
        assertEquals("3", result.items.get(2).item);
        assertEquals(9, result.items.get(0).carrier);
        assertThrows(UnsupportedOperationException.class, () -> result.items.clear());
        result.checkOwner(() -> "a");
        assertThrows(RepostCleaner.AccountChanged.class, () -> result.checkOwner(() -> "b"));
        assertThrows(RepostCleaner.AccountChanged.class, () -> result.checkOwner(() -> null));
    }

    @Test public void unknownShapeOrRefusalCannotReturnAPartialSelection() throws Exception {
        Reply badCode = new Reply(false, "2");
        badCode.status_code = 1;
        Reply badType = new Reply(false, "2");
        badType.status_code = "0";
        Reply badList = new Reply(false);
        badList.repostList = null;
        Reply badMore = new Reply(false);
        badMore.hasMore = 0;
        for (Object bad : new Object[] { null, new Object(), badCode, badType, badList, badMore,
                new Reply(false, "0"), new Reply(false, " "), new Reply(false, "1a"), new Reply(false, "") }) {
            assertThrows(IOException.class, () -> count(offset -> offset == 0 ? new Reply(true, "11") : bad));
        }
    }

    @Test public void endOfListIsMandatoryEvenAtThePageLimit() throws Exception {
        assertTrue(count(offset -> new Reply(false)).items.isEmpty());
        assertThrows(IOException.class, () -> count(offset -> new Reply(true, "9")));
        assertThrows(IOException.class, () -> count(offset -> new Reply(true)));
        AtomicInteger pages = new AtomicInteger();
        assertThrows(IOException.class, () -> count(offset -> new Reply(true, "" + pages.incrementAndGet())));
        assertEquals(500, pages.get());
        assertEquals(500, count(offset -> new Reply(offset < 499L * 20, "" + (offset + 1))).items.size());
    }

    @Test public void cancellationNeverStartsAnotherRequestOrReturnsAStaleConfirmation() {
        AtomicBoolean open = new AtomicBoolean(true);
        AtomicInteger calls = new AtomicInteger();
        assertThrows(InterruptedException.class, () -> RepostCleaner.collect("a", () -> "a", 9, offset -> {
            calls.incrementAndGet();
            open.set(false);
            return new Reply(false, "1");
        }, open::get, ignored -> fail("late update"), 0));
        assertEquals(1, calls.get());
        assertThrows(InterruptedException.class, () -> RepostCleaner.collect("a", () -> "a", 9, offset -> {
            fail("closed sheet");
            return null;
        }, open::get, ignored -> fail("late update"), 0));
    }

    @Test public void accountSwitchDuringCountDiscardsTheResponse() {
        AtomicBoolean same = new AtomicBoolean(true);
        assertThrows(RepostCleaner.AccountChanged.class, () ->
                RepostCleaner.collect("a", () -> same.get() ? "a" : "b", 9, offset -> {
                    same.set(false);
                    return new Reply(false, "1");
                }, () -> true, ignored -> fail("account changed"), 0));
    }
}
