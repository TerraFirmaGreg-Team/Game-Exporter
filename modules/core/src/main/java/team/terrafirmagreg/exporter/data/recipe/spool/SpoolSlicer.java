package team.terrafirmagreg.exporter.data.recipe.spool;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.contract.id.ResourceId;
import team.terrafirmagreg.exporter.data.recipe.RecipeKey;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.engine.spec.options.ModIdFilter;
import tools.jackson.databind.JsonNode;

public final class SpoolSlicer {
    public static final int DEFAULT_BLOCK_ROWS = 128;
    public static final int DEFAULT_BLOCK_BYTES = 262144;

    private static final Comparator<SpooledRecipe> ROW_ORDER = Comparator.comparing(
                    (SpooledRecipe recipe) -> recipe.order, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(recipe -> recipe.category)
            .thenComparing(recipe -> recipe.bareId);

    private final RecipeSpool spool;
    private final ModIdFilter filter;
    private final int maxRows;
    private final int maxBytes;

    public SpoolSlicer(RecipeSpool spool, ModIdFilter filter) {
        this(spool, filter, DEFAULT_BLOCK_ROWS, DEFAULT_BLOCK_BYTES);
    }

    public SpoolSlicer(RecipeSpool spool, ModIdFilter filter, int maxRows, int maxBytes) {
        this.spool = spool;
        this.filter = filter;
        this.maxRows = maxRows;
        this.maxBytes = maxBytes;
    }

    public List<String> partitions() throws IOException {
        List<String> partitions = spool.partitions();
        partitions.sort(String::compareTo);
        return partitions;
    }

    public List<SpooledRecipe> readPartition(String partition) throws IOException {
        Map<String, SpooledRecipe> deduped = new LinkedHashMap<>();
        for (RecipeSpool.SpooledRecord record : spool.read(partition)) {
            String scopedKey = new String(record.key(), StandardCharsets.UTF_8);
            SpooledRecipe recipe = parse(scopedKey, record);
            if (recipe == null) {
                continue;
            }
            deduped.put(scopedKey, recipe);
        }
        List<SpooledRecipe> out = new ArrayList<>(deduped.values());
        out.sort(ROW_ORDER);
        return out;
    }

    private SpooledRecipe parse(String scopedKey, RecipeSpool.SpooledRecord record) {
        String bareId = RecipeKey.idOf(scopedKey);
        JsonNode meta;
        try {
            meta = DumpJson.readTree(new String(record.meta(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return null;
        }
        SpooledRecipe recipe = new SpooledRecipe();
        recipe.scopedKey = scopedKey;
        recipe.bareId = bareId;
        recipe.entryBytes = record.entry();
        recipe.order = meta.hasNonNull("o") ? meta.get("o").asInt() : null;
        recipe.image = meta.hasNonNull("im") ? meta.get("im").asString() : null;
        recipe.w = meta.hasNonNull("w") ? meta.get("w").asInt() : null;
        recipe.h = meta.hasNonNull("h") ? meta.get("h").asInt() : null;
        recipe.rowInputs = strings(meta.get("ri"));
        recipe.rowOutputs = strings(meta.get("ro"));
        recipe.edgesIn = strings(meta.get("ei"));
        recipe.edgesOut = strings(meta.get("eo"));
        recipe.demandItems = strings(meta.get("di"));
        recipe.demandBlocks = strings(meta.get("db"));
        recipe.demandFluids = strings(meta.get("df"));
        recipe.demandTextures = strings(meta.get("dt"));
        recipe.demandEntities = strings(meta.get("de"));
        int split = scopedKey.indexOf('|');
        recipe.category = split < 0 ? "" : scopedKey.substring(0, split);
        return recipe;
    }

    private static List<String> strings(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode value : node) {
                out.add(value.asString());
            }
        }
        return out;
    }

    public boolean passFilter(SpooledRecipe recipe) {
        return filter == null || filter.allowsAll() || filter.allowsNamespacedId(recipe.bareId);
    }

    public boolean validId(SpooledRecipe recipe) {
        try {
            ResourceId.parse(recipe.bareId);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public boolean validCategory(SpooledRecipe recipe) {
        if (recipe.category == null || recipe.category.isBlank()) {
            return false;
        }
        try {
            ResourceId.parse(recipe.category);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public int oversizedBlocks;

    public List<BlockBatch> slice(String partition, List<SpooledRecipe> sorted) {
        String prefix = partition + "/blocks/";
        List<BlockBatch> batches = new ArrayList<>();
        List<SpooledRecipe> block = new ArrayList<>();
        int blockNumber = 0;
        long bytes = 2;
        for (SpooledRecipe recipe : sorted) {
            long entryBytes = canonicalEntryBytes(recipe);
            if (!block.isEmpty() && (block.size() >= maxRows || bytes + 1 + entryBytes > maxBytes)) {
                batches.add(new BlockBatch(prefix + blockNumber++ + ".json", List.copyOf(block)));
                block = new ArrayList<>();
                bytes = 2;
            }
            if (block.isEmpty() && entryBytes + 2 > maxBytes) {
                oversizedBlocks++;
            }
            bytes += entryBytes + (block.isEmpty() ? 0 : 1);
            recipe.bucket = prefix + blockNumber + ".json";
            block.add(recipe);
        }
        if (!block.isEmpty()) {
            batches.add(new BlockBatch(prefix + blockNumber + ".json", List.copyOf(block)));
        }
        return batches;
    }

    public static long canonicalEntryBytes(SpooledRecipe recipe) {
        return quotedKeyBytes(recipe.bareId) + 1 + recipe.entryBytes.length;
    }

    private static long quotedKeyBytes(String bareId) {
        return bareId.getBytes(StandardCharsets.UTF_8).length + 2L;
    }

    public static byte[] assembleBlock(List<SpooledRecipe> entries) {
        List<SpooledRecipe> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(recipe -> recipe.bareId));
        int total = 2;
        for (SpooledRecipe recipe : sorted) {
            total += quotedKeyBytes(recipe.bareId) + 1 + recipe.entryBytes.length + 1;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(total);
        out.write('{');
        boolean first = true;
        for (SpooledRecipe recipe : sorted) {
            if (!first) {
                out.write(',');
            }
            first = false;
            out.write('"');
            out.write(
                    recipe.bareId.getBytes(StandardCharsets.UTF_8),
                    0,
                    recipe.bareId.getBytes(StandardCharsets.UTF_8).length);
            out.write('"');
            out.write(':');
            out.write(recipe.entryBytes, 0, recipe.entryBytes.length);
        }
        out.write('}');
        return out.toByteArray();
    }

    public PreparedRecipeRow row(SpooledRecipe recipe) {
        return new PreparedRecipeRow(
                recipe.bareId,
                recipe.category,
                recipe.bucket,
                recipe.order,
                recipe.rowInputs,
                recipe.rowOutputs,
                recipe.image,
                recipe.w,
                recipe.h);
    }

    public static final class SpooledRecipe {
        public String scopedKey;
        public String bareId;
        public String category;
        public byte[] entryBytes;
        public Integer order;
        public String image;
        public Integer w;
        public Integer h;
        public List<String> rowInputs = List.of();
        public List<String> rowOutputs = List.of();
        public List<String> edgesIn = List.of();
        public List<String> edgesOut = List.of();
        public List<String> demandItems = List.of();
        public List<String> demandBlocks = List.of();
        public List<String> demandFluids = List.of();
        public List<String> demandTextures = List.of();
        public List<String> demandEntities = List.of();
        public String bucket;
    }

    public static final class BlockBatch {
        public final String path;
        public final List<SpooledRecipe> entries;

        BlockBatch(String path, List<SpooledRecipe> entries) {
            this.path = path;
            this.entries = entries;
        }
    }
}
