package team.terrafirmagreg.exporter.modern.texture;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitProfile;
import team.terrafirmagreg.exporter.util.ExportLog;

public final class BlitProfiles {
    private static final Map<String, BlitProfile> PROFILES = new ConcurrentHashMap<>();

    private BlitProfiles() {}

    public static BlitProfile get(String category) {
        return category == null ? null : PROFILES.get(category);
    }

    public static void put(String category, BlitProfile profile) {
        if (category == null || profile == null || PROFILES.putIfAbsent(category, profile) != null) {
            return;
        }
        logProfile(category, profile, null);
    }

    public static void replace(String category, BlitProfile profile) {
        if (category == null || profile == null) {
            return;
        }
        BlitProfile previous = PROFILES.put(category, profile);
        if (previous != profile) {
            logProfile(category, profile, previous);
        }
    }

    private static void logProfile(String category, BlitProfile profile, BlitProfile previous) {
        String origin = previous == null ? "" : " (replacing divergent profile)";
        if (profile.capped()) {
            ExportLog.info(
                    "EMI card category {} blit profile discarded ({} of {} draws animated, over cap){}",
                    category,
                    profile.suppressed().cardinality(),
                    profile.reference().size(),
                    origin);
        } else if (profile.animated()) {
            ExportLog.info(
                    "EMI card category {} blit profile: {} animated of {} draws{}",
                    category,
                    profile.suppressed().cardinality(),
                    profile.reference().size(),
                    origin);
        }
    }

    public static Set<String> categories() {
        return Set.copyOf(PROFILES.keySet());
    }

    public static int animatedCategories() {
        int count = 0;
        for (BlitProfile profile : PROFILES.values()) {
            if (profile.animated()) {
                count++;
            }
        }
        return count;
    }

    public static int cappedCategories() {
        int count = 0;
        for (BlitProfile profile : PROFILES.values()) {
            if (profile.capped()) {
                count++;
            }
        }
        return count;
    }
}
