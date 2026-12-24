package com.golda.patchertiktok;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How much was watched, by day and by creator. Days are counted from 1970 in the phone's time zone.
 * The log stays small however much is watched: a year of days and the creators watched the most.
 */
final class WatchLog {
    private static final int FORMAT = 1;
    static final int DAYS = 366;
    /** Creators that are kept. The least watched ones go once there are twice as many. */
    static final int CREATORS = 500;

    /** One day, or several together. */
    static final class Sum {
        int videos;
        long ms;
    }

    static final class Creator {
        final String id;
        String name;
        long ms;

        Creator(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private final TreeMap<Integer, Sum> days = new TreeMap<>();
    private final Map<String, Creator> creators = new HashMap<>();
    private final Sum total = new Sum();
    private int since;

    boolean isEmpty() { return total.ms == 0; }

    /** The first day with anything on it. */
    int since() { return since; }

    Sum total() { return total; }

    Sum day(int day) { return sum(day, day); }

    Sum sum(int first, int last) {
        Sum sum = new Sum();
        for (Sum day : days.subMap(first, true, last, true).values()) {
            sum.videos += day.videos;
            sum.ms += day.ms;
        }
        return sum;
    }

    /** The creators watched the longest, longest first. */
    List<Creator> top(int count) {
        List<Creator> all = new ArrayList<>(creators.values());
        all.sort((a, b) -> a.ms != b.ms ? Long.compare(b.ms, a.ms) : a.id.compareTo(b.id));
        return all.subList(0, Math.min(count, all.size()));
    }

    /** @param creator null while it is not known; {@code another}: this begins another video */
    void add(int day, String creator, String name, long ms, boolean another) {
        if (isEmpty()) since = day;
        add(total, ms, another);
        add(days.computeIfAbsent(day, key -> new Sum()), ms, another);
        if (days.size() > DAYS) days.pollFirstEntry();
        if (creator == null) return;
        Creator watched = creators.computeIfAbsent(creator, id -> new Creator(id, name));
        // People rename themselves.
        watched.name = name;
        watched.ms += ms;
        if (creators.size() <= 2 * CREATORS) return;
        List<Creator> kept = top(CREATORS);
        creators.clear();
        for (Creator each : kept) creators.put(each.id, each);
    }

    private static void add(Sum sum, long ms, boolean another) {
        sum.ms += ms;
        if (another) sum.videos++;
    }

    void write(DataOutput out) throws IOException {
        out.writeInt(FORMAT);
        out.writeInt(since);
        write(out, total);
        out.writeInt(days.size());
        for (Map.Entry<Integer, Sum> day : days.entrySet()) {
            out.writeInt(day.getKey());
            write(out, day.getValue());
        }
        out.writeInt(creators.size());
        for (Creator creator : creators.values()) {
            out.writeUTF(creator.id);
            out.writeUTF(creator.name);
            out.writeLong(creator.ms);
        }
    }

    static WatchLog read(DataInput in) throws IOException {
        if (in.readInt() != FORMAT) throw new IOException("unknown format");
        WatchLog log = new WatchLog();
        log.since = in.readInt();
        read(in, log.total);
        for (int left = in.readInt(); left > 0; left--) {
            int day = in.readInt();
            read(in, log.days.computeIfAbsent(day, key -> new Sum()));
        }
        for (int left = in.readInt(); left > 0; left--) {
            Creator creator = new Creator(in.readUTF(), in.readUTF());
            creator.ms = in.readLong();
            log.creators.put(creator.id, creator);
        }
        return log;
    }

    private static void write(DataOutput out, Sum sum) throws IOException {
        out.writeInt(sum.videos);
        out.writeLong(sum.ms);
    }

    private static void read(DataInput in, Sum sum) throws IOException {
        sum.videos = in.readInt();
        sum.ms = in.readLong();
    }
}
