package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class TypedEditsTest {
    private static final class Queue implements TypedEdits.Queue {
        Runnable next;
        boolean accept = true;
        public boolean post(Runnable task, long delayMs) {
            assertEquals(200, delayMs);
            assertNull(next);
            if (accept) next = task;
            return accept;
        }
        public void remove(Runnable task) {
            if (next == task) next = null;
        }
        void tick() {
            Runnable task = next;
            next = null;
            if (task != null) task.run();
        }
    }

    @Test public void burstOfKeystrokesPersistsOnlyTheLastValue() {
        Queue queue = new Queue();
        TypedEdits edits = new TypedEdits(queue);
        StringBuilder text = new StringBuilder();
        List<String> writes = new ArrayList<>();
        Runnable save = () -> writes.add(text.toString());
        for (char c : "ru, en, uk".toCharArray()) {
            text.append(c);
            edits.changed(save);
        }
        assertTrue(writes.isEmpty());
        queue.tick();
        edits.flush();
        assertEquals(Collections.singletonList("ru, en, uk"), writes);
    }

    @Test public void changingFieldsOrLeavingSavesOnceEvenWithoutATimerTick() {
        Queue queue = new Queue();
        TypedEdits edits = new TypedEdits(queue);
        List<String> writes = new ArrayList<>();
        edits.changed(() -> writes.add("words"));
        edits.changed(() -> writes.add("authors"));
        assertEquals(Collections.singletonList("words"), writes);
        edits.flush();
        edits.flush();
        queue.tick();
        assertNull(queue.next);
        assertEquals(Arrays.asList("words", "authors"), writes);
    }

    @Test public void detachedQueueFallsBackToImmediateSave() {
        Queue queue = new Queue();
        queue.accept = false;
        TypedEdits edits = new TypedEdits(queue);
        List<String> writes = new ArrayList<>();
        edits.changed(() -> writes.add("saved"));
        assertEquals(Collections.singletonList("saved"), writes);
    }
}
