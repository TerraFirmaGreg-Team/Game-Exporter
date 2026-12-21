package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record IconRow(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable IconDisplay display,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable ProjectedSprite sprite,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<IconVariant> variants) {}
