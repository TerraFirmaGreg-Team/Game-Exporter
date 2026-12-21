package team.terrafirmagreg.exporter.engine.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class TaskPoolTest {

    private static TaskPool pool(CancellationToken cancellation) {
        return new TaskPool(cancellation, new CallerLane(cancellation, Thread.currentThread()));
    }

    /**
     * Interrupts the calling thread once the submitted task has started, then releases the task after the interrupt has
     * landed. Returns the release latch so tests decide what the task does next.
     */
    private static Thread interruptOnceWhileBlocked(Thread target, CountDownLatch started, CountDownLatch release) {
        Thread watchdog = new Thread(() -> {
            try {
                started.await();
                Thread.sleep(30);
                target.interrupt();
                Thread.sleep(150);
                release.countDown();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        watchdog.start();
        return watchdog;
    }

    @Test
    void interruptedAwaitReAwaitsSameFutureUntilCompletion() throws Exception {
        CancellationToken cancellation = new CancellationToken();
        TaskPool pool = pool(cancellation);
        Thread watchdog = null;
        try {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            AtomicBoolean finished = new AtomicBoolean();
            Future<?> future = pool.submit(() -> {
                started.countDown();
                release.await();
                finished.set(true);
            });
            watchdog = interruptOnceWhileBlocked(Thread.currentThread(), started, release);

            IOException failure =
                    assertThrows(IOException.class, () -> pool.drain(List.of(future), 0, RunTasks.DrainProgress.NONE));
            watchdog.join();

            assertTrue(
                    finished.get(),
                    "an interrupted await must re-await the same future instead of skipping it unfinished");
            assertInstanceOf(InterruptedException.class, failure.getCause());
            assertEquals(
                    0,
                    failure.getCause().getSuppressed().length,
                    "a single interrupt must be recorded once, not cascade into per-future failures");
            assertTrue(cancellation.isCancelled(), "interruption still cancels the run after the batch is awaited");
        } finally {
            Thread.interrupted();
            if (watchdog != null) {
                watchdog.join(1000);
            }
            pool.shutdownNow();
        }
    }

    @Test
    void interruptedAwaitDoesNotMaskRealTaskFailure() throws Exception {
        CancellationToken cancellation = new CancellationToken();
        TaskPool pool = pool(cancellation);
        Thread watchdog = null;
        try {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            Future<?> future = pool.submit(() -> {
                started.countDown();
                release.await();
                throw new IllegalStateException("real boom");
            });
            watchdog = interruptOnceWhileBlocked(Thread.currentThread(), started, release);

            IOException failure =
                    assertThrows(IOException.class, () -> pool.drain(List.of(future), 0, RunTasks.DrainProgress.NONE));
            watchdog.join();

            Throwable cause = failure.getCause();
            assertInstanceOf(IllegalStateException.class, cause, "the real task failure must win over the interrupt");
            assertEquals("real boom", cause.getMessage());
            assertTrue(
                    Arrays.stream(cause.getSuppressed()).anyMatch(InterruptedException.class::isInstance),
                    "the interrupt must survive as suppressed context, not replace the task failure");
        } finally {
            Thread.interrupted();
            if (watchdog != null) {
                watchdog.join(1000);
            }
            pool.shutdownNow();
        }
    }

    @Test
    void drainWithoutInterruptCompletesCleanly() throws Exception {
        CancellationToken cancellation = new CancellationToken();
        TaskPool pool = pool(cancellation);
        try {
            AtomicBoolean first = new AtomicBoolean();
            AtomicBoolean second = new AtomicBoolean();
            Future<?> one = pool.submit(() -> first.set(true));
            Future<?> two = pool.submit(() -> second.set(true));
            pool.drain(List.of(one, two), 0, RunTasks.DrainProgress.NONE);
            assertTrue(first.get());
            assertTrue(second.get());
        } finally {
            Thread.interrupted();
            pool.shutdownNow();
        }
    }

    @Test
    void taskFailureSurfacesWithUnwrappedCause() throws Exception {
        CancellationToken cancellation = new CancellationToken();
        TaskPool pool = pool(cancellation);
        try {
            CountDownLatch boom = new CountDownLatch(1);
            Future<?> future = pool.submit(() -> {
                boom.countDown();
                throw new IllegalStateException("direct boom");
            });
            boom.await(5, TimeUnit.SECONDS);
            IOException failure =
                    assertThrows(IOException.class, () -> pool.drain(List.of(future), 0, RunTasks.DrainProgress.NONE));
            assertInstanceOf(IllegalStateException.class, failure.getCause());
            assertEquals("direct boom", failure.getCause().getMessage());
        } finally {
            Thread.interrupted();
            pool.shutdownNow();
        }
    }
}
