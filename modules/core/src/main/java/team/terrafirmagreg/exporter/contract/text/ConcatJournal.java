package team.terrafirmagreg.exporter.contract.text;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public final class ConcatJournal {

    public static final int DEFAULT_CAPACITY = 32768;
    public static final int MAX_CAPACITY = 1 << 30;

    private static final VarHandle SLOTS = MethodHandles.arrayElementVarHandle(Object[].class);

    private final Object[] ring;
    private final int mask;
    private final AtomicLong tail = new AtomicLong();

    public ConcatJournal() {
        this(DEFAULT_CAPACITY);
    }

    public ConcatJournal(int capacity) {
        if (capacity < 1 || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("capacity outside 1.." + MAX_CAPACITY + ": " + capacity);
        }
        int size = 1;
        while (size < capacity) {
            size <<= 1;
        }
        this.ring = new Object[size];
        this.mask = size - 1;
    }

    public int capacity() {
        return ring.length;
    }

    public long evictions() {
        return Math.max(0, tail.get() - ring.length);
    }

    public void record(String key, String value) {
        if (key == null || key.isEmpty() || value == null || value.isEmpty() || key.equals(value)) {
            return;
        }
        long sequence = tail.getAndIncrement();
        Entry entry = new Entry(sequence, Thread.currentThread().threadId(), key, value);
        SLOTS.setRelease(ring, (int) (sequence & mask), entry);
    }

    public long mark() {
        return tail.get();
    }

    public List<Entry> slice(long fromSeq, long toSeq) {
        return slice(fromSeq, toSeq, -1L);
    }

    public List<Entry> slice(long fromSeq, long toSeq, long threadId) {
        if (toSeq <= fromSeq) {
            return List.of();
        }
        long first = Math.max(fromSeq, tail.get() - ring.length);
        List<Entry> out = new ArrayList<>();
        for (long sequence = first; sequence < toSeq; sequence++) {
            Object slot = SLOTS.getAcquire(ring, (int) (sequence & mask));
            if (!(slot instanceof Entry entry) || entry.sequence() != sequence) {
                continue;
            }
            if (threadId >= 0 && entry.thread() != threadId) {
                continue;
            }
            out.add(entry);
        }
        return List.copyOf(out);
    }

    public record Entry(long sequence, long thread, String key, String value) {}
}
