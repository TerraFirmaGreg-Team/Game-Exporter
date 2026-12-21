package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

public record IconVariant(
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable JsonNode tag,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable IconDisplay display,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable ProjectedSprite sprite) {}
