package team.terrafirmagreg.exporter.dump.io;

import java.util.Objects;
import tools.jackson.databind.node.ObjectNode;

public record NdjsonScan<T>(ObjectNode metadata, NdjsonRowTransform<T> rowTransform) {
    public NdjsonScan {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(rowTransform, "rowTransform");
        metadata = metadata.deepCopy();
    }
}
