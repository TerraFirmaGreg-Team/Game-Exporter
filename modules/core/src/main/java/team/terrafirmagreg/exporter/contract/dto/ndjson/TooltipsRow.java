package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record TooltipsRow(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable TooltipDisplay display,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<TooltipVariant> variants) {}
