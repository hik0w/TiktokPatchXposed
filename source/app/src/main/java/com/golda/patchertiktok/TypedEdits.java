package com.golda.patchertiktok;

/**
 * Coalesces rapid edits on the UI thread, without delaying switches or navigation.
 * Each field supplies one stable writer, which reads its latest text only when committed.
 */
final class TypedEdits implements Runnable {
    interface Queue {
        boolean post(Runnable task, long delayMs);
        void remove(Runnable task);
    }

    private final Queue queue;
    private Runnable pending;

    TypedEdits(Queue queue) { this.queue = queue; }

    void changed(Runnable writer) {
        if (pending != null) {
            if (pending == writer) queue.remove(this);
            else flush();
        }
        pending = writer;
        if (!queue.post(this, 200)) run();
    }

    void flush() {
        if (pending == null) return;
        queue.remove(this);
        run();
    }

    @Override public void run() {
        Runnable writer = pending;
        pending = null;
        if (writer != null) writer.run();
    }
}
