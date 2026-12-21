package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record NdjsonIdsEnvelope(
        @JsonProperty("$v") int version,
        String shape,
        @JsonProperty("$ids") List<String> ids) {
    public NdjsonIdsEnvelope {
        ids = ids == null ? List.of() : List.copyOf(ids);
    }
}
