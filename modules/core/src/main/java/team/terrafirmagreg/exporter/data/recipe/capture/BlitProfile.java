package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.BitSet;
import java.util.List;

public record BlitProfile(List<BlitKey> reference, BitSet suppressed, boolean capped) {
    public static final double MAX_SUPPRESSED_FRACTION = 0.25;

    public static BlitProfile of(List<BlitKey> reference, BitSet suppressed) {
        List<BlitKey> keys = List.copyOf(reference);
        BitSet indices = (BitSet) suppressed.clone();
        int count = indices.cardinality();
        boolean capped = !keys.isEmpty() && count > 0 && (double) count / keys.size() > MAX_SUPPRESSED_FRACTION;
        return new BlitProfile(keys, indices, capped);
    }

    public BitSet suppression() {
        return capped ? new BitSet() : suppressed;
    }

    public boolean verify(List<BlitKey> actual) {
        return BlitSequences.matchesStructure(reference, actual, suppressed);
    }

    public boolean animated() {
        return !capped && !suppressed.isEmpty();
    }
}
