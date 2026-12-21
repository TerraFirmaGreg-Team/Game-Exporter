package team.terrafirmagreg.exporter.modern.recipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import team.terrafirmagreg.exporter.engine.run.RunTasks;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;
import team.terrafirmagreg.exporter.util.ExportLog;

final class SceneJobs {

    private static final long SCENE_AWAIT_SLICE_MS = 50;

    record SceneJob(String id, String category, CompletableFuture<SceneOutcome> outcome) {}

    record SceneOutcome(
            List<SceneCapture.DrawnText> texts,
            List<SceneCapture.DrawnItem> items,
            List<CardWidget> tips,
            Map<String, Object> extra,
            SceneCapture.Result glbScene) {}

    private final List<SceneJob> jobs = new ArrayList<>();
    private final Map<String, SceneJob> pending = new HashMap<>();
    private final RunScope scope;
    private final CardStats stats;
    private final ExportLog.WarnCap warnCap;

    SceneJobs(RunScope scope, CardStats stats, ExportLog.WarnCap warnCap) {
        this.scope = scope;
        this.stats = stats;
        this.warnCap = warnCap;
    }

    void submit(String id, String category, RunTasks.ThrowingSupplier<SceneOutcome> filterWork) {
        SceneJob job = new SceneJob(id, category, scope.tasks().supply(filterWork));
        jobs.add(job);
        pending.put(id, job);
    }

    SceneJob pending(String id) {
        return pending.get(id);
    }

    void drain(BiConsumer<SceneJob, SceneOutcome> applier) {
        try {
            for (SceneJob job : jobs) {
                SceneOutcome outcome = await(job);
                if (outcome != null) {
                    applier.accept(job, outcome);
                }
            }
        } finally {
            jobs.clear();
            pending.clear();
        }
    }

    private SceneOutcome await(SceneJob job) {
        while (true) {
            try {
                return job.outcome().get(SCENE_AWAIT_SLICE_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ignored) {
                scope.cancellation().throwIfCancelled();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } catch (ExecutionException | CancellationException e) {
                warnCap.warn(
                        "card scene {} filter failed: {}",
                        job.id(),
                        String.valueOf(e.getCause() == null ? e : e.getCause()));
                return null;
            }
        }
    }

    static Map<String, Object> extraOf(SceneJob job) {
        if (job == null) {
            return null;
        }
        try {
            SceneOutcome outcome = job.outcome().join();
            return outcome == null ? null : outcome.extra();
        } catch (Throwable t) {
            return null;
        }
    }
}
