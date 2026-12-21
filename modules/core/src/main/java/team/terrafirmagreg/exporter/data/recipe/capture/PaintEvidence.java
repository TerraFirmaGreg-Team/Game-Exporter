package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.ArrayList;
import java.util.List;

public record PaintEvidence(
        List<SuppressedRegion> suppressed, List<SuppressedRegion> standard, List<SuppressedRegion> rendered) {

    public PaintEvidence {
        suppressed = suppressed == null ? List.of() : List.copyOf(suppressed);
        standard = standard == null ? List.of() : List.copyOf(standard);
        rendered = rendered == null ? List.of() : List.copyOf(rendered);
    }

    public PaintEvidence union(PaintEvidence other) {
        if (other == null) {
            return this;
        }
        return new PaintEvidence(
                unionRegions(suppressed, other.suppressed()),
                unionRegions(standard, other.standard()),
                unionRegions(rendered, other.rendered()));
    }

    public static List<SuppressedRegion> unionRegions(List<SuppressedRegion> a, List<SuppressedRegion> b) {
        if (a == null || a.isEmpty()) {
            return b == null ? List.of() : List.copyOf(b);
        }
        if (b == null || b.isEmpty()) {
            return List.copyOf(a);
        }
        List<SuppressedRegion> out = new ArrayList<>(a);
        for (SuppressedRegion region : b) {
            if (!out.contains(region)) {
                out.add(region);
            }
        }
        return List.copyOf(out);
    }
}
