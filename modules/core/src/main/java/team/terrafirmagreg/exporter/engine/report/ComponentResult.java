package team.terrafirmagreg.exporter.engine.report;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.*;
import team.terrafirmagreg.exporter.contract.dto.meta.Capabilities;
import team.terrafirmagreg.exporter.engine.demand.ResourceDemand;
import team.terrafirmagreg.exporter.engine.spec.ComponentKey;

public record ComponentResult(
        ComponentKey id,
        Status status,
        Set<String> ownedModIds,
        ResourceDemand resourceDemand,
        List<String> diagnostics,
        Capabilities capabilities,
        Map<String, Integer> counts) {
    public static ComponentResultBuilder builder(ComponentKey id) {
        return new ComponentResultBuilder(id);
    }

    public static ComponentResult skipped(ComponentKey id, String reason) {
        return builder(id).status(Status.SKIPPED).diagnostic(reason).build();
    }

    public enum Status {
        OK("ok"),
        SKIPPED("skipped"),
        MISSING("missing");

        private final String id;

        Status(String id) {
            this.id = id;
        }

        @JsonValue
        public String id() {
            return id;
        }
    }
}
