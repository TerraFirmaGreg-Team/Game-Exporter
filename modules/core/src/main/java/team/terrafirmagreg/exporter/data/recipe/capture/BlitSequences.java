package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.BitSet;
import java.util.List;

public final class BlitSequences {
    private BlitSequences() {}

    public static BitSet diff(List<BlitKey> first, List<BlitKey> second) {
        BitSet out = new BitSet();
        int shared = Math.min(first.size(), second.size());
        for (int i = 0; i < shared; i++) {
            if (!first.get(i).matchesContent(second.get(i))) {
                out.set(i);
            }
        }
        int longer = Math.max(first.size(), second.size());
        if (longer > shared) {
            out.set(shared, longer);
        }
        return out;
    }

    public static boolean matchesStructure(List<BlitKey> reference, List<BlitKey> actual, BitSet skip) {
        if (reference.size() != actual.size()) {
            return false;
        }
        for (int i = 0; i < reference.size(); i++) {
            if (skip.get(i)) {
                continue;
            }
            if (!reference.get(i).matchesStructure(actual.get(i))) {
                return false;
            }
        }
        return true;
    }
}
