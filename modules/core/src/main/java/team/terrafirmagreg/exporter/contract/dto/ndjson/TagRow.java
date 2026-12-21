package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record TagRow(
        String id,
        String registry,
        boolean replace,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<String> members,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<Integer> usedBy,

        @JsonInclude(JsonInclude.Include.NON_EMPTY) @Nullable
        List<Integer> producedBy) {}
