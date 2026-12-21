package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record NdjsonPagesEnvelope(
        @JsonProperty("$v") int version,
        String shape,
        @JsonProperty("$pages") List<NdjsonSpritePage> pages) {
    public NdjsonPagesEnvelope {
        pages = pages == null ? List.of() : List.copyOf(pages);
    }
}
