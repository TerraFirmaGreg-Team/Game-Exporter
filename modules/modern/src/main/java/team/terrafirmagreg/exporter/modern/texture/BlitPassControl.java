package team.terrafirmagreg.exporter.modern.texture;

import java.util.BitSet;
import java.util.List;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitClassifier;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitKey;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitProfile;

public final class BlitPassControl {
    private static final BitSet NONE = new BitSet();

    private final String category;
    private final BlitProfile profile;
    private BlitClassifier classifier;
    private BitSet suppress = NONE;
    private boolean divergent;

    private BlitPassControl(String category, BlitProfile profile, BlitClassifier classifier) {
        this.category = category;
        this.profile = profile;
        this.classifier = classifier;
        if (profile != null) {
            this.suppress = profile.suppression();
        }
    }

    public static BlitPassControl open(String category, boolean syncCategory) {
        BlitProfile profile = BlitProfiles.get(category);
        if (profile == null && !syncCategory && category != null) {
            return new BlitPassControl(category, null, new BlitClassifier());
        }
        return new BlitPassControl(category, profile, null);
    }

    public void begin() {
        if (classifier != null || profile != null) {
            BlitCapture.begin(suppress);
        }
    }

    public void end() {
        List<BlitKey> keys = BlitCapture.end();
        if (keys.isEmpty()) {
            return;
        }
        if (classifier != null) {
            suppress = classifier.feed(keys);
            return;
        }
        if (profile != null && !divergent && !profile.verify(keys)) {
            divergent = true;
            classifier = new BlitClassifier();
            suppress = classifier.feed(keys);
        }
    }

    public boolean diverged() {
        return divergent;
    }

    public boolean classifying() {
        return classifier != null;
    }

    public void finish() {
        if (classifier == null) {
            return;
        }
        if (!divergent && classifier.passes() > 0) {
            BlitProfiles.put(category, classifier.profile());
        } else if (divergent && classifier.passes() >= 2) {
            BlitProfiles.replace(category, classifier.profile());
        }
    }
}
