package team.terrafirmagreg.exporter.contract.dto.ndjson;

import java.util.List;
import java.util.Objects;

public record NdjsonDocument<E, R>(E envelope, List<R> rows) {
    public NdjsonDocument {
        Objects.requireNonNull(envelope, "envelope");
        rows = List.copyOf(rows);
    }
}
