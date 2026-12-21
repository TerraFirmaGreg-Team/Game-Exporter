package team.terrafirmagreg.exporter.contract.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ConcatJournalTest {

    @Test
    void largeCapacityRoundsToPowerOfTwo() {
        assertEquals(32768, new ConcatJournal().capacity());
        assertEquals(32768, new ConcatJournal(30000).capacity());
        assertEquals(65536, new ConcatJournal(32769).capacity());
    }

    @Test
    void recordsAndSlicesInSequenceOrder() {
        ConcatJournal journal = new ConcatJournal();
        journal.record("test.one", "One");
        long from = journal.mark();
        journal.record("test.two", "Two");
        journal.record("test.three", "Three");
        long to = journal.mark();

        List<ConcatJournal.Entry> slice = journal.slice(from - 1, to);

        assertEquals(3, slice.size());
        assertEquals("test.one", slice.get(0).key());
        assertEquals("test.two", slice.get(1).key());
        assertEquals("test.three", slice.get(2).key());
        assertTrue(slice.get(0).sequence() < slice.get(1).sequence());
        assertTrue(slice.get(1).sequence() < slice.get(2).sequence());
    }

    @Test
    void emptyAndBlankValuesAreNotRecorded() {
        ConcatJournal journal = new ConcatJournal();
        long before = journal.mark();
        journal.record(null, "value");
        journal.record("key", null);
        journal.record("", "value");
        journal.record("key", "");

        assertEquals(before, journal.mark());
    }

    @Test
    void sliceOutsideWindowIsEmpty() {
        ConcatJournal journal = new ConcatJournal();
        journal.record("test.one", "One");
        long to = journal.mark();

        assertTrue(journal.slice(to, to).isEmpty());
        assertTrue(journal.slice(to + 10, to + 20).isEmpty());
        assertTrue(journal.slice(5, 2).isEmpty());
    }

    @Test
    void evictionDropsOldestEntries() {
        ConcatJournal journal = new ConcatJournal(4);
        for (int i = 0; i < 10; i++) {
            journal.record("test.key" + i, "value" + i);
        }
        long to = journal.mark();

        List<ConcatJournal.Entry> slice = journal.slice(0, to);

        assertEquals(4, slice.size());
        assertEquals("test.key6", slice.getFirst().key());
        assertEquals("test.key9", slice.getLast().key());
        assertEquals(6, journal.evictions());
    }

    @Test
    void threadFilterKeepsMatchingThreadOnly() throws InterruptedException {
        ConcatJournal journal = new ConcatJournal();
        long mainThread = Thread.currentThread().threadId();
        journal.record("test.main", "Main");
        long[] otherThread = new long[1];
        Thread worker = new Thread(() -> {
            otherThread[0] = Thread.currentThread().threadId();
            journal.record("test.worker", "Worker");
        });
        worker.start();
        worker.join();
        long to = journal.mark();

        List<ConcatJournal.Entry> all = journal.slice(-1, to);
        List<ConcatJournal.Entry> mainOnly = journal.slice(-1, to, mainThread);
        List<ConcatJournal.Entry> workerOnly = journal.slice(-1, to, otherThread[0]);

        assertEquals(2, all.size());
        assertEquals(1, mainOnly.size());
        assertEquals("test.main", mainOnly.getFirst().key());
        assertEquals(1, workerOnly.size());
        assertEquals("test.worker", workerOnly.getFirst().key());
    }

    @Test
    void concurrentWritersKeepEverySequence() throws InterruptedException {
        ConcatJournal journal = new ConcatJournal(1024);
        int writers = 8;
        int perWriter = 100;
        ExecutorService pool = Executors.newFixedThreadPool(writers);
        CountDownLatch ready = new CountDownLatch(writers);
        CountDownLatch start = new CountDownLatch(1);
        for (int w = 0; w < writers; w++) {
            int id = w;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                for (int i = 0; i < perWriter; i++) {
                    journal.record("test.writer" + id, "value" + i);
                }
            });
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        long to = journal.mark();

        List<ConcatJournal.Entry> slice = journal.slice(-1, to);

        assertEquals(writers * perWriter, slice.size());
        for (int i = 1; i < slice.size(); i++) {
            assertTrue(slice.get(i - 1).sequence() < slice.get(i).sequence());
        }
    }

    @Test
    void concurrentReadsSeeOnlyWholeEntries() throws InterruptedException {
        ConcatJournal journal = new ConcatJournal(128);
        int total = 2000;
        AtomicBoolean writing = new AtomicBoolean(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            try {
                while (writing.get()) {
                    long to = journal.mark();
                    for (ConcatJournal.Entry entry : journal.slice(0, to)) {
                        int sequence = (int) entry.sequence();
                        if (!entry.key().equals("test.key" + sequence)
                                || !entry.value().equals("value" + sequence)) {
                            throw new AssertionError("torn journal entry at sequence " + sequence);
                        }
                    }
                }
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        reader.start();
        for (int i = 0; i < total; i++) {
            journal.record("test.key" + i, "value" + i);
        }
        writing.set(false);
        reader.join(10_000);

        assertFalse(reader.isAlive());
        assertNull(failure.get());
    }
}
