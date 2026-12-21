package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

public record ItemRow(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer maxCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String rarity,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String block,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer order) {}
