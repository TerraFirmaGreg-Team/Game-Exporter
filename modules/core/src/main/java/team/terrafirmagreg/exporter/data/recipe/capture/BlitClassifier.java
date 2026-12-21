package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.BitSet;
import java.util.List;

public final class BlitClassifier {
    private final BitSet suppressed = new BitSet();
    private List<BlitKey> reference;
    private int passes;

    public BitSet feed(List<BlitKey> keys) {
        if (reference != null) {
            suppressed.or(BlitSequences.diff(reference, keys));
        }
        reference = List.copyOf(keys);
        passes++;
        return suppressed();
    }

    public BitSet suppressed() {
        return (BitSet) suppressed.clone();
    }

    public List<BlitKey> reference() {
        return reference == null ? List.of() : reference;
    }

    public int passes() {
        return passes;
    }

    public boolean animated() {
        return !suppressed.isEmpty();
    }

    public BlitProfile profile() {
        return BlitProfile.of(reference(), suppressed);
    }
}
