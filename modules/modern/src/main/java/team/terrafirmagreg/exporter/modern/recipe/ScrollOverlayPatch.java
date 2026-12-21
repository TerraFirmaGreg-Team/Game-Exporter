package team.terrafirmagreg.exporter.modern.recipe;

import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.contract.id.ResourceId;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeLayoutPass;

@UtilityClass
class ScrollOverlayPatch {
    static void patchScrollOverlays(List<RecipeLayoutPass.Capture> captures, Map<String, String> imageSrcs) {
        if (captures == null || captures.isEmpty()) {
            return;
        }
        for (RecipeLayoutPass.Capture capture : captures) {
            if (capture == null || capture.properties() == null) {
                continue;
            }
            Object raw = capture.properties().get("scroll");
            if (!(raw instanceof Map<?, ?> scrollMap)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> scroll = (Map<String, Object>) scrollMap;
            patchOverlaySrc(scroll, capture.imageId(), imageSrcs);
        }
    }

    static void patchOverlaySrc(Map<String, Object> scroll, String imageId, Map<String, String> imageSrcs) {
        if (!(scroll.get("overlay") instanceof Boolean)) {
            return;
        }
        String src = imageSrcs.get(imageId + ".overlay");
        if (src != null && !src.startsWith("assets/")) {
            String namespace = null;
            try {
                namespace = ResourceId.parse(imageId).namespace();
            } catch (IllegalArgumentException ignored) {
            }
            src = namespace == null ? null : "assets/" + namespace + "/" + src;
        }
        if (src != null) {
            scroll.put("overlay", src);
        } else {
            scroll.remove("overlay");
            scroll.remove("overlayW");
            scroll.remove("overlayH");
        }
    }
}
