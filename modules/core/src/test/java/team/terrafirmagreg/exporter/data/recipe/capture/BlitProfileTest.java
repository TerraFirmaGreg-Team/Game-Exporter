package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class BlitProfileTest {

    private static BlitKey key(long bytes, long frameless) {
        return new BlitKey(bytes, frameless, 7, 1, 4, 4);
    }

    @Test
    void uncappedProfileExposesSuppression() {
        BitSet suppressed = new BitSet();
        suppressed.set(1);
        BlitProfile profile = BlitProfile.of(List.of(key(1, 10), key(2, 20), key(3, 30), key(4, 40)), suppressed);
        assertFalse(profile.capped());
        assertTrue(profile.suppression().get(1));
        assertTrue(profile.animated());
    }

    @Test
    void overCapProfileDiscardsSuppression() {
        List<BlitKey> reference = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            reference.add(key(i, i * 10));
        }
        BitSet suppressed = new BitSet();
        suppressed.set(0);
        suppressed.set(1);

        BlitProfile profile = BlitProfile.of(reference, suppressed);
        assertTrue(profile.capped());
        assertTrue(profile.suppression().isEmpty());
        assertFalse(profile.animated());
    }

    @Test
    void exactlyAtCapIsNotCapped() {
        List<BlitKey> reference = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            reference.add(key(i, i * 10));
        }
        BitSet suppressed = new BitSet();
        suppressed.set(0);

        BlitProfile profile = BlitProfile.of(reference, suppressed);
        assertFalse(profile.capped());
        assertTrue(profile.suppression().get(0));
    }

    @Test
    void emptySuppressionIsNeitherAnimatedNorCapped() {
        BlitProfile profile = BlitProfile.of(List.of(key(1, 10), key(2, 20)), new BitSet());
        assertFalse(profile.capped());
        assertFalse(profile.animated());
        assertTrue(profile.suppression().isEmpty());
    }

    @Test
    void verifyPassesForIdenticalStructure() {
        BitSet suppressed = new BitSet();
        suppressed.set(1);
        List<BlitKey> reference = List.of(key(1, 10), key(2, 20));
        BlitProfile profile = BlitProfile.of(reference, suppressed);

        assertTrue(profile.verify(List.of(key(5, 10), key(99, 99))));
    }

    @Test
    void verifyFailsForStructuralChange() {
        BitSet suppressed = new BitSet();
        suppressed.set(1);
        List<BlitKey> reference = List.of(key(1, 10), key(2, 20));
        BlitProfile profile = BlitProfile.of(reference, suppressed);
        assertFalse(profile.verify(List.of(key(1, 11), key(2, 20))));
    }

    @Test
    void verifyFailsForLengthMismatch() {
        BlitProfile profile = BlitProfile.of(List.of(key(1, 10)), new BitSet());
        assertFalse(profile.verify(List.of(key(1, 10), key(2, 20))));
        assertFalse(profile.verify(List.of()));
    }
}
