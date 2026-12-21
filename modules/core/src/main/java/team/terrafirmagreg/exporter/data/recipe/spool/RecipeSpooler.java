package team.terrafirmagreg.exporter.data.recipe.spool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeCategoryLayout;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeEntry;
import team.terrafirmagreg.exporter.contract.id.ResourceId;
import team.terrafirmagreg.exporter.contract.ref.TaggedReference;
import team.terrafirmagreg.exporter.data.recipe.RecipeEdges;
import team.terrafirmagreg.exporter.data.recipe.RecipeKey;
import team.terrafirmagreg.exporter.data.recipe.RecipeProjection;
import team.terrafirmagreg.exporter.data.recipe.RecipeSnapshot;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.engine.demand.ResourceDemand;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class RecipeSpooler {
    private final RecipeSpool spool;
    private final ResourceDemand.Builder demandAggregate = ResourceDemand.builder();
    private int written;

    public RecipeSpooler(RecipeSpool spool) {
        this.spool = spool;
    }

    public ResourceDemand demand() {
        return demandAggregate.build();
    }

    public int written() {
        return written;
    }

    public void accept(String scopedKey, RecipeEntry entry, RecipeCategoryLayout layout) throws IOException {
        String bareId = RecipeKey.idOf(scopedKey);
        String idNs = "invalid";
        try {
            ResourceId parsedId = ResourceId.parse(bareId);
            idNs = parsedId.namespace();
            bareId = parsedId.id();
            scopedKey = RecipeKey.scoped(entry.category(), bareId);
        } catch (IllegalArgumentException ignored) {
        }
        String catNs = "invalid";
        String catPath = "invalid";
        try {
            ResourceId category = ResourceId.parse(entry.category());
            catNs = category.namespace();
            catPath = category.path();
        } catch (IllegalArgumentException ignored) {
        }
        String partition = "data/" + idNs + "/recipes/" + catNs + "/" + catPath;
        byte[] entryBytes = DumpJson.toCanonicalJsonBytes(entry);
        PreparedRecipeRow row = RecipeProjection.prepare(bareId, entry, null, layout);
        RecipeEdges.Io io = RecipeEdges.io(entry, layout);
        ResourceDemand.Builder demand = ResourceDemand.builder();
        RecipeSnapshot.collect(entry, demand);
        RecipeSnapshot.collect(entry, demandAggregate);
        byte[] meta = DumpJson.toCompactJsonBytes(meta(entry, row, io, demand.build()));
        spool.write(partition, scopedKey.getBytes(StandardCharsets.UTF_8), meta, entryBytes);
        written++;
    }

    private static ObjectNode meta(RecipeEntry entry, PreparedRecipeRow row, RecipeEdges.Io io, ResourceDemand demand) {
        ObjectNode meta = DumpJson.mapper().createObjectNode();
        if (entry.order() != null) {
            meta.put("o", entry.order());
        }
        if (row.image() != null) {
            meta.put("im", row.image());
        }
        if (row.w() != null) {
            meta.put("w", row.w());
        }
        if (row.h() != null) {
            meta.put("h", row.h());
        }
        meta.set("ri", strings(row.inputs()));
        meta.set("ro", strings(row.outputs()));
        meta.set("ei", refs(io.in()));
        meta.set("eo", refs(io.out()));
        meta.set("di", strings(new ArrayList<>(demand.itemIds())));
        meta.set("db", strings(new ArrayList<>(demand.blockIds())));
        meta.set("df", strings(new ArrayList<>(demand.fluidIds())));
        meta.set("dt", strings(new ArrayList<>(demand.textureIds())));
        meta.set("de", strings(new ArrayList<>(demand.entityRefs())));
        return meta;
    }

    private static ArrayNode strings(List<String> values) {
        ArrayNode out = DumpJson.mapper().createArrayNode();
        for (String value : values) {
            out.add(value);
        }
        return out;
    }

    private static ArrayNode refs(List<TaggedReference> refs) {
        ArrayNode out = DumpJson.mapper().createArrayNode();
        for (TaggedReference ref : refs) {
            out.add(EdgeRefCodec.encode(ref));
        }
        return out;
    }
}
