package team.terrafirmagreg.exporter.engine.demand;

import java.util.Map;
import java.util.Set;
import team.terrafirmagreg.exporter.contract.dto.tag.TagEntry;

public record ResourceDemand(
        Set<String> itemIds,
        Set<String> blockIds,
        Set<String> fluidIds,
        Set<String> textureIds,
        Set<String> entityIds,
        Set<String> entityRefs,
        Set<String> modelIds,
        Map<String, String> textureAliases) {

    public static ResourceDemand empty() {
        return new ResourceDemand(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Map.of());
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isEmpty() {
        return itemIds.isEmpty()
                && blockIds.isEmpty()
                && fluidIds.isEmpty()
                && textureIds.isEmpty()
                && entityIds.isEmpty()
                && entityRefs.isEmpty()
                && modelIds.isEmpty()
                && textureAliases.isEmpty();
    }

    public Set<String> namespaces() {
        return DemandIds.namespaces(this);
    }

    public ResourceDemand merge(ResourceDemand other) {
        if (other == null || other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        return builder().merge(this).merge(other).build();
    }

    public ResourceDemand expandItemTags(Map<String, TagEntry> tagsById) {
        return ResourceDemandBuilder.expandItemTags(this, tagsById);
    }

    public static final class Builder extends ResourceDemandBuilder {}
}
