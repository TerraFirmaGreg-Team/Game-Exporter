package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;
import team.terrafirmagreg.exporter.contract.ref.TaggedReference;

public record BlockRow(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable TaggedReference item,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer order) {}
