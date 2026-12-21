package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record NdjsonResolveEnvelope(
        @JsonProperty("$v") int version,
        String shape,
        @JsonProperty("$buckets") List<String> buckets,
        @JsonProperty("$categories") List<String> categories) {
    public NdjsonResolveEnvelope {
        buckets = buckets == null ? List.of() : List.copyOf(buckets);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }
}
