package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

public record FluidRow(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer order) {}
