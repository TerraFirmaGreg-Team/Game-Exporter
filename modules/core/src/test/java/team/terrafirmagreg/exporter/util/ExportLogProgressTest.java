package team.terrafirmagreg.exporter.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ExportLogProgressTest {

    @Test
    void doneForcesFinalEmissionInsideThrottleWindow() {
        ExportLog.Progress progress = ExportLog.progress("test.progress", 0);
        progress.step(1000);
        assertEquals(1000, progress.emittedCount(), "first count-mode emission crosses the 1000-step cadence");
        progress.step(1);
        // done() lands well inside the 50ms throttle window of the first emission;
        // the final tally must still be emitted rather than swallowed by the window
        progress.done();
        assertEquals(1001, progress.emittedCount(), "done() must force-emit the final tally");
    }

    @Test
    void doneIsSilentWhenFinalCountAlreadyEmitted() {
        ExportLog.Progress progress = ExportLog.progress("test.progress", 0);
        progress.step(1000);
        long emitted = progress.emittedCount();
        progress.step(0);
        progress.done();
        assertEquals(emitted, progress.emittedCount(), "done() must not re-emit an unchanged tally");
    }

    @Test
    void doneEmitsEvenWithoutAnyPriorEmission() {
        ExportLog.Progress progress = ExportLog.progress("test.progress", 0);
        progress.step(5);
        assertEquals(-1, progress.emittedCount(), "five steps stay below the count-mode cadence");
        progress.done();
        assertEquals(5, progress.emittedCount());
    }

    @Test
    void countModeEmitsRoughlyEveryThousandSteps() throws Exception {
        ExportLog.Progress progress = ExportLog.progress("test.progress", 0);
        progress.step(1000);
        assertEquals(1000, progress.emittedCount());

        progress.step(500);
        progress.step(499);
        assertEquals(1000, progress.emittedCount(), "999 steps after the last emission stay below the cadence");

        // the 50ms throttle window also gates count-mode emissions, so let it lapse
        // before crossing the next thousand boundary
        Thread.sleep(60);
        progress.step(1);
        assertEquals(2000, progress.emittedCount(), "crossing the next thousand emits once the throttle window lapsed");
    }
}
