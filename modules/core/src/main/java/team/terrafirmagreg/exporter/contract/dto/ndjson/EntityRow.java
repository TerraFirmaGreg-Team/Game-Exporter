package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;
import team.terrafirmagreg.exporter.contract.dto.entry.VariantEntry;
import team.terrafirmagreg.exporter.contract.text.Display;

public record EntityRow(
        String id,
        Display display,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String texture,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String model,
        List<VariantEntry> variants,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer order) {
    public EntityRow {
        variants = variants == null ? List.of() : List.copyOf(variants);
    }
}
