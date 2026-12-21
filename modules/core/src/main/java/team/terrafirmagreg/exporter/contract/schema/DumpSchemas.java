package team.terrafirmagreg.exporter.contract.schema;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.contract.dto.catalog.PreparedCatalog;
import team.terrafirmagreg.exporter.contract.dto.group.StackGroup;
import team.terrafirmagreg.exporter.contract.dto.guide.GuideBook;
import team.terrafirmagreg.exporter.contract.dto.guide.GuideCategory;
import team.terrafirmagreg.exporter.contract.dto.guide.GuideEntry;
import team.terrafirmagreg.exporter.contract.dto.manifest.DumpManifest;
import team.terrafirmagreg.exporter.contract.dto.meta.*;
import team.terrafirmagreg.exporter.contract.dto.ndjson.BlockRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.EntityRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.FluidRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.IconRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.ItemRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonDocument;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonEnvelope;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonIdsEnvelope;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonKindEnvelope;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonPagesEnvelope;
import team.terrafirmagreg.exporter.contract.dto.ndjson.NdjsonResolveEnvelope;
import team.terrafirmagreg.exporter.contract.dto.ndjson.RecipeResolveRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.StringRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.TagRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.TooltipsRow;
import team.terrafirmagreg.exporter.contract.dto.ndjson.UsesRow;
import team.terrafirmagreg.exporter.contract.dto.quest.QuestBookData;
import team.terrafirmagreg.exporter.contract.dto.quest.QuestChapter;
import team.terrafirmagreg.exporter.contract.dto.quest.QuestChapterGroups;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeCategory;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeEntry;
import team.terrafirmagreg.exporter.contract.dto.tab.TabEntry;
import tools.jackson.core.type.TypeReference;

@UtilityClass
public class DumpSchemas {
    public static final String REPORT = "meta/report";
    public static final String QUEST_DATA = "data/quests/data";
    public static final String QUEST_CHAPTER_GROUPS = "data/quests/chapter_groups";
    public static final String QUEST_CHAPTER = "data/quests/chapter";
    public static final String GUIDE_BOOK = "data/guides/book";
    public static final String GUIDE_CATEGORY = "data/guides/category";
    private static final Type RECIPES = typeOf(new TypeReference<Map<String, RecipeEntry>>() {});
    private static final Type GUIDE_ENTRIES = typeOf(new TypeReference<Map<String, GuideEntry>>() {});
    private static final Type STRING_MAP = typeOf(new TypeReference<Map<String, String>>() {});

    public static List<DumpSchema> all() {
        return List.of(
                schema("manifest", DumpManifest.class),
                schema(REPORT, DumpReport.class),
                rows("registry/items", NdjsonEnvelope.class, ItemRow.class),
                rows("registry/items/icons", NdjsonPagesEnvelope.class, IconRow.class),
                rows("registry/items/tooltips", NdjsonEnvelope.class, TooltipsRow.class),
                rows("registry/items/uses", NdjsonIdsEnvelope.class, UsesRow.class),
                rows("registry/blocks", NdjsonEnvelope.class, BlockRow.class),
                rows("registry/blocks/icons", NdjsonPagesEnvelope.class, IconRow.class),
                rows("registry/blocks/tooltips", NdjsonEnvelope.class, TooltipsRow.class),
                rows("registry/blocks/uses", NdjsonIdsEnvelope.class, UsesRow.class),
                rows("registry/fluids", NdjsonEnvelope.class, FluidRow.class),
                rows("registry/fluids/icons", NdjsonPagesEnvelope.class, IconRow.class),
                rows("registry/fluids/tooltips", NdjsonEnvelope.class, TooltipsRow.class),
                rows("registry/fluids/uses", NdjsonIdsEnvelope.class, UsesRow.class),
                rows("registry/entities", NdjsonEnvelope.class, EntityRow.class),
                rows("registry/entities/tooltips", NdjsonEnvelope.class, TooltipsRow.class),
                rows("registry/entities/uses", NdjsonIdsEnvelope.class, UsesRow.class),
                rows("registry/tabs", NdjsonEnvelope.class, TabEntry.class),
                rows("registry/tags", NdjsonIdsEnvelope.class, TagRow.class),
                rows("registry/recipe_categories", NdjsonEnvelope.class, RecipeCategory.class),
                rows("registry/groups", NdjsonEnvelope.class, StackGroup.class),
                schema("registry/catalog", PreparedCatalog.class),
                schema("data/recipes/recipe", RECIPES),
                rows("data/index/recipes", NdjsonKindEnvelope.class, PreparedRecipeRow.class),
                rows("registry/recipes", NdjsonResolveEnvelope.class, RecipeResolveRow.class),
                schema("assets/models/model", STRING_MAP),
                schema(QUEST_DATA, QuestBookData.class),
                schema(QUEST_CHAPTER_GROUPS, QuestChapterGroups.class),
                schema(QUEST_CHAPTER, QuestChapter.class),
                schema(GUIDE_BOOK, GuideBook.class),
                schema(GUIDE_CATEGORY, GuideCategory.class),
                schema("data/guides/entry", GUIDE_ENTRIES),
                rows("keybinds", NdjsonKindEnvelope.class, StringRow.class),
                rows("lang/bucket", NdjsonKindEnvelope.class, StringRow.class));
    }

    private static DumpSchema schema(String path, Type type) {
        return DumpSchema.document(path, type);
    }

    private static DumpSchema rows(String path, Class<?> envelope, Type row) {
        return DumpSchema.rows(path, parameterized(NdjsonDocument.class, envelope, row));
    }

    private static Type typeOf(TypeReference<?> type) {
        return type.getType();
    }

    private static Type parameterized(Class<?> raw, Type... arguments) {
        return new ParameterizedTypeImpl(raw, arguments);
    }

    private static final class ParameterizedTypeImpl implements ParameterizedType {
        private final Type raw;
        private final Type[] arguments;

        private ParameterizedTypeImpl(Type raw, Type[] arguments) {
            this.raw = Objects.requireNonNull(raw, "raw");
            this.arguments = Objects.requireNonNull(arguments, "arguments").clone();
        }

        @Override
        public Type[] getActualTypeArguments() {
            return arguments.clone();
        }

        @Override
        public Type getRawType() {
            return raw;
        }

        @Override
        public Type getOwnerType() {
            return null;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ParameterizedType type
                    && raw.equals(type.getRawType())
                    && Arrays.equals(arguments, type.getActualTypeArguments());
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(arguments) ^ raw.hashCode();
        }

        @Override
        public String toString() {
            return getTypeName();
        }
    }
}
