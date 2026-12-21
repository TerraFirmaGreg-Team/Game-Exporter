package team.terrafirmagreg.exporter.contract.dto.ndjson;

import java.util.List;

public record RecipeResolveRow(String id, List<List<Object>> rows) {
    public RecipeResolveRow {
        rows = List.copyOf(rows);
    }
}
