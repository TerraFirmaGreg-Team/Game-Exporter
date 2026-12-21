package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

public record TooltipVariant(
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable JsonNode tag,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable TooltipDisplay display) {}
