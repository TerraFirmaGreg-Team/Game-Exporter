package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class BlitSequencesTest {

    private static BlitKey key(long bytes, long frameless) {
        return new BlitKey(bytes, frameless, 7, 1, 4, 4);
    }

    @Test
    void diffIdenticalSequencesIsEmpty() {
        List<BlitKey> first = List.of(key(1, 10), key(2, 20), key(3, 30));
        List<BlitKey> second = List.of(key(1, 10), key(2, 20), key(3, 30));
        assertTrue(BlitSequences.diff(first, second).isEmpty());
    }

    @Test
    void diffMarksChangedIndex() {
        List<BlitKey> first = List.of(key(1, 10), key(2, 20), key(3, 30));
        List<BlitKey> second = List.of(key(1, 10), key(99, 20), key(3, 30));
        BitSet diff = BlitSequences.diff(first, second);
        assertEquals(1, diff.cardinality());
        assertTrue(diff.get(1));
    }

    @Test
    void diffMarksTailOnLengthMismatch() {
        List<BlitKey> first = List.of(key(1, 10), key(2, 20));
        List<BlitKey> second = List.of(key(1, 10), key(2, 20), key(3, 30), key(4, 40));
        BitSet diff = BlitSequences.diff(first, second);
        assertTrue(diff.get(2));
        assertTrue(diff.get(3));
        assertFalse(diff.get(0));
        assertFalse(diff.get(1));
    }

    @Test
    void diffMarksTailWhenSecondShorter() {
        List<BlitKey> first = List.of(key(1, 10), key(2, 20), key(3, 30));
        List<BlitKey> second = List.of(key(1, 10));
        BitSet diff = BlitSequences.diff(first, second);
        assertTrue(diff.get(1));
        assertTrue(diff.get(2));
        assertFalse(diff.get(0));
    }

    @Test
    void diffTreatsPositionShiftAsContentChange() {

        List<BlitKey> first = List.of(key(1, 10));
        List<BlitKey> second = List.of(key(2, 10));
        BitSet diff = BlitSequences.diff(first, second);
        assertTrue(diff.get(0));
    }

    @Test
    void structureIgnoresPositionShift() {
        List<BlitKey> reference = List.of(key(1, 10), key(2, 20));
        List<BlitKey> actual = List.of(key(5, 10), key(6, 20));
        assertTrue(BlitSequences.matchesStructure(reference, actual, new BitSet()));
    }

    @Test
    void structureFailsOnFramelessChange() {
        List<BlitKey> reference = List.of(key(1, 10), key(2, 20));
        List<BlitKey> actual = List.of(key(1, 10), key(2, 21));
        assertFalse(BlitSequences.matchesStructure(reference, actual, new BitSet()));
    }

    @Test
    void structureFailsOnLengthMismatch() {
        List<BlitKey> reference = List.of(key(1, 10));
        List<BlitKey> actual = List.of(key(1, 10), key(2, 20));
        assertFalse(BlitSequences.matchesStructure(reference, actual, new BitSet()));
    }

    @Test
    void structureSkipsSuppressedIndices() {
        List<BlitKey> reference = List.of(key(1, 10), key(2, 20));
        List<BlitKey> actual = List.of(key(1, 10), key(2, 99));
        BitSet skip = new BitSet();
        skip.set(1);
        assertTrue(BlitSequences.matchesStructure(reference, actual, skip));
    }

    @Test
    void structureFailsOnTextureChange() {
        List<BlitKey> reference = List.of(new BlitKey(1, 10, 7, 1, 4, 4));
        List<BlitKey> actual = List.of(new BlitKey(1, 10, 8, 1, 4, 4));
        assertFalse(BlitSequences.matchesStructure(reference, actual, new BitSet()));
    }

    @Test
    void structureFailsOnVertexCountChange() {
        List<BlitKey> reference = List.of(new BlitKey(1, 10, 7, 1, 4, 4));
        List<BlitKey> actual = List.of(new BlitKey(1, 10, 7, 1, 4, 6));
        assertFalse(BlitSequences.matchesStructure(reference, actual, new BitSet()));
    }
}
