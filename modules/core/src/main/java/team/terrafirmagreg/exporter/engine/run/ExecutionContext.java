package team.terrafirmagreg.exporter.engine.run;

import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import team.terrafirmagreg.exporter.engine.graph.MergeKey;
import team.terrafirmagreg.exporter.engine.graph.OutputKey;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ExecutionContext {
    private final String componentId;
    private final Set<OutputKey<?>> declaredOutputs;
    private final ExecutionOutputs outputs;
    private final RunScope scope;

    public String componentId() {
        return componentId;
    }

    public RunScope scope() {
        return scope;
    }

    public <T> T require(OutputKey<T> key) {
        return outputs.require(key);
    }

    public <T> Optional<T> find(OutputKey<T> key) {
        return outputs.find(key);
    }

    public <T> void publish(OutputKey<T> key, T value) {
        if (!declaredOutputs.contains(key)) {
            throw new IllegalArgumentException(componentId + " did not declare output " + key.name());
        }
        outputs.put(key, value);
    }

    public <T> void contribute(MergeKey<T> key, T part) {
        outputs.contribute(key, part);
    }

    public <T> Optional<T> findMerged(MergeKey<T> key) {
        return outputs.findMerged(key);
    }
}
