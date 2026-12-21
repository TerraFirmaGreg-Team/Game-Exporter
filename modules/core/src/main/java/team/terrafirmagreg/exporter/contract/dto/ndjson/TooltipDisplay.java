package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import team.terrafirmagreg.exporter.contract.text.DumpText;

public record TooltipDisplay(
        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<DumpText> tooltip,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        Map<String, List<DumpText>> tooltipMods) {}
