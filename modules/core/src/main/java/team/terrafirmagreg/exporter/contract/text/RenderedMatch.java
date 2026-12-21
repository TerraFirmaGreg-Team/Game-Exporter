package team.terrafirmagreg.exporter.contract.text;

import java.util.List;

record RenderedMatch(String key, List<RenderedArgument> with) {
    RenderedMatch {
        with = with == null ? List.of() : List.copyOf(with);
    }
}
