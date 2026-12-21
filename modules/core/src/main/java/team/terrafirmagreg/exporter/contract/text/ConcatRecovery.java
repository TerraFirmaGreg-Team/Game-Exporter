package team.terrafirmagreg.exporter.contract.text;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import team.terrafirmagreg.exporter.util.ExportLog;

public final class ConcatRecovery {

    private static final Object CONFIG_LOCK = new Object();
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();
    private static final AtomicInteger CAPTURE_DEPTH = new AtomicInteger();
    private static final AtomicInteger SESSION_DEPTH = new AtomicInteger();
    private static volatile ConcatJournal journal = new ConcatJournal();
    private static volatile ConcatDecomposer.Rules rules = ConcatDecomposer.DEFAULT_RULES;

    private ConcatRecovery() {}

    public static Session activate() {
        synchronized (CONFIG_LOCK) {
            if (CAPTURE_DEPTH.get() == 0) {
                journal = new ConcatJournal(journal.capacity());
            }
            SESSION_DEPTH.incrementAndGet();
            CAPTURE_DEPTH.incrementAndGet();
        }
        return new Session();
    }

    public static Context open() {
        ConcatJournal active = journal;
        return openAt(active, active.mark());
    }

    public static Context openAt(long fromSequence) {
        return openAt(journal, fromSequence);
    }

    private static Context openAt(ConcatJournal active, long fromSequence) {
        CAPTURE_DEPTH.incrementAndGet();
        Context context = new Context(active, fromSequence, CURRENT.get());
        CURRENT.set(context);
        return context;
    }

    public static void configure(ConcatDecomposer.Rules value) {
        synchronized (CONFIG_LOCK) {
            ensureInactive();
            rules = value == null ? ConcatDecomposer.DEFAULT_RULES : value;
        }
    }

    public static void configure(ConcatOptions value) {
        synchronized (CONFIG_LOCK) {
            ensureInactive();
            ConcatOptions next = value == null ? ConcatOptions.DEFAULT : value;
            rules = next.rules();
            ConcatJournal replacement = new ConcatJournal(next.journalCapacity());
            if (journal.capacity() != replacement.capacity()) {
                journal = replacement;
            }
        }
    }

    private static void ensureInactive() {
        if (CAPTURE_DEPTH.get() != 0) {
            throw new IllegalStateException("concat capture is active");
        }
    }

    public static long mark() {
        return journal.mark();
    }

    public static void record(String key, String value) {
        if (CAPTURE_DEPTH.get() > 0) {
            journal.record(key, value);
        }
    }

    public static void recordTranslation(String key, String fallback, String value) {
        if (value != null && !value.equals(fallback)) {
            record(key, value);
        }
    }

    public static DumpText recover(String baked, Supplier<DumpText> exactTemplate) {
        DumpText recovered = exactTemplate.get();
        if (recovered != null) {
            return recovered;
        }
        if (baked == null || baked.isEmpty()) {
            return null;
        }
        Context context = CURRENT.get();
        if (context == null || context.closed) {
            return null;
        }
        ConcatDecomposition decomposition = new ConcatDecomposer(rules).decompose(context.snapshot(), baked);
        return decomposition == null ? null : decomposition.toDumpText();
    }

    private static void close(Context context) {
        if (context.closed) {
            return;
        }
        context.closed = true;
        if (CURRENT.get() == context) {
            if (context.previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(context.previous);
            }
        }
        CAPTURE_DEPTH.decrementAndGet();
    }

    static Context current() {
        return CURRENT.get();
    }

    static int journalCapacity() {
        return journal.capacity();
    }

    static long journalEvictions() {
        return journal.evictions();
    }

    private static void logEvictions(ConcatJournal active, long evictions) {
        if (evictions > 0) {
            ExportLog.warn("concat journal evicted {} entries (capacity {})", evictions, active.capacity());
        }
    }

    public static final class Session implements AutoCloseable {
        private final long evictionStart = journal.evictions();
        private boolean closed;

        private Session() {}

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                ConcatJournal active = journal;
                CAPTURE_DEPTH.decrementAndGet();
                if (SESSION_DEPTH.decrementAndGet() == 0) {
                    logEvictions(active, Math.max(0, active.evictions() - evictionStart));
                }
            }
        }
    }

    public static final class Context implements AutoCloseable {
        private final ConcatJournal journal;
        private final long fromSequence;
        private final Context previous;
        private boolean closed;

        private Context(ConcatJournal journal, long fromSequence, Context previous) {
            this.journal = journal;
            this.fromSequence = fromSequence;
            this.previous = previous;
        }

        List<ConcatJournal.Entry> snapshot() {
            return journal.slice(fromSequence, journal.mark());
        }

        @Override
        public void close() {
            ConcatRecovery.close(this);
        }
    }
}
