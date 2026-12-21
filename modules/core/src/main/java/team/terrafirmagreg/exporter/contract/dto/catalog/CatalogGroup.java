package team.terrafirmagreg.exporter.contract.dto.catalog;

import java.util.List;
import org.jspecify.annotations.Nullable;
import team.terrafirmagreg.exporter.contract.text.DumpText;

public record CatalogGroup(String id, @Nullable DumpText name, List<String> members) {}
