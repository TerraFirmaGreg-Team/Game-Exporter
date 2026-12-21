package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

public record ProjectedSprite(
        int x,
        int y,
        int w,
        int h,
        int p,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String tint,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String tintColor) {}
