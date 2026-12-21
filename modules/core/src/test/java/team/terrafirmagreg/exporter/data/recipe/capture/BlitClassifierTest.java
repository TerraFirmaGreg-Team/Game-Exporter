package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class BlitClassifierTest {

    private static BlitKey key(long bytes, long frameless) {
        return new BlitKey(bytes, frameless, 7, 1, 4, 4);
    }

    @Test
    void firstFeedProducesNoSuppression() {
        BlitClassifier classifier = new BlitClassifier();
        BitSet suppression = classifier.feed(List.of(key(1, 10), key(2, 20)));
        assertTrue(suppression.isEmpty());
        assertEquals(1, classifier.passes());
        assertFalse(classifier.animated());
    }

    @Test
    void staticSequenceNeverSuppresses() {
        BlitClassifier classifier = new BlitClassifier();
        List<BlitKey> pass = List.of(key(1, 10), key(2, 20), key(3, 30));
        classifier.feed(pass);
        classifier.feed(pass);
        BitSet suppression = classifier.feed(pass);
        assertTrue(suppression.isEmpty());
        assertEquals(3, classifier.passes());
        assertFalse(classifier.animated());
    }

    @Test
    void animatedIndexDetectedOnSecondPass() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10), key(2, 20)));
        BitSet suppression = classifier.feed(List.of(key(1, 10), key(99, 20)));
        assertTrue(suppression.get(1));
        assertFalse(suppression.get(0));
        assertTrue(classifier.animated());
    }

    @Test
    void suppressionAccumulatesAcrossPasses() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10), key(2, 20), key(3, 30)));
        classifier.feed(List.of(key(9, 10), key(2, 20), key(3, 30)));
        BitSet suppression = classifier.feed(List.of(key(1, 10), key(2, 20), key(8, 30)));
        assertTrue(suppression.get(0));
        assertFalse(suppression.get(1));
        assertTrue(suppression.get(2));
    }

    @Test
    void suppressionMarksStaySetOnceDetected() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10), key(2, 20)));
        classifier.feed(List.of(key(1, 10), key(99, 20)));

        BitSet suppression = classifier.feed(List.of(key(1, 10), key(2, 20)));
        assertTrue(suppression.get(1));
    }

    @Test
    void lengthGrowthMarksTail() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10), key(2, 20)));
        BitSet suppression = classifier.feed(List.of(key(1, 10), key(2, 20), key(3, 30)));
        assertTrue(suppression.get(2));
        assertFalse(suppression.get(0));
    }

    @Test
    void profileCarriesReferenceAndSuppression() {
        BlitClassifier classifier = new BlitClassifier();
        List<BlitKey> first = List.of(key(1, 10), key(2, 20), key(3, 30), key(4, 40), key(5, 50));
        classifier.feed(first);
        classifier.feed(List.of(key(1, 10), key(99, 20), key(3, 30), key(4, 40), key(5, 50)));
        BlitProfile profile = classifier.profile();
        assertEquals(5, profile.reference().size());
        assertTrue(profile.suppressed().get(1));
        assertTrue(profile.animated());
    }

    @Test
    void emptyClassifierProfileIsNotAnimated() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10)));
        BlitProfile profile = classifier.profile();
        assertFalse(profile.animated());
        assertFalse(profile.capped());
    }

    @Test
    void suppressionBitSetIsDefensiveCopy() {
        BlitClassifier classifier = new BlitClassifier();
        classifier.feed(List.of(key(1, 10)));
        classifier.feed(List.of(key(9, 10)));
        BitSet first = classifier.suppressed();
        first.clear(0);
        assertTrue(classifier.suppressed().get(0));
    }
}
