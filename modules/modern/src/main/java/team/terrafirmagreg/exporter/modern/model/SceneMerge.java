package team.terrafirmagreg.exporter.modern.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.data.recipe.capture.PaintEvidence;
import team.terrafirmagreg.exporter.modern.model.SceneCapture.DrawnEntity;
import team.terrafirmagreg.exporter.modern.model.SceneCapture.DrawnItem;
import team.terrafirmagreg.exporter.modern.model.SceneCapture.DrawnText;
import team.terrafirmagreg.exporter.modern.model.SceneCapture.Rect;
import team.terrafirmagreg.exporter.modern.model.SceneCapture.Result;

@UtilityClass
public class SceneMerge {

    private record DrawnKey(int x, int y, Item item, CompoundTag tag) {}

    private record DrawnTextKey(int x, int y, int color, DumpText payload) {}

    record MergedBlocks(Map<BlockPos, BlockState> blocks, BlockAndTintGetter sceneLevel) {}

    public Result merge(Result prev, Result next) {
        if (prev == null) {
            return next;
        }
        if (next == null) {
            return prev;
        }
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>(prev.blocks());
        blocks.putAll(next.blocks());
        List<DrawnItem> items = next.items().isEmpty() ? prev.items() : next.items();
        Map<String, DrawnEntity> entities = new LinkedHashMap<>();
        for (DrawnEntity entity : prev.entities()) {
            entities.merge(entity.id(), entity, SceneMerge::mergeEntity);
        }
        for (DrawnEntity entity : next.entities()) {
            entities.merge(entity.id(), entity, SceneMerge::mergeEntity);
        }
        Map<DrawnTextKey, DrawnText> texts = new LinkedHashMap<>();
        for (DrawnText text : prev.texts()) {
            texts.putIfAbsent(new DrawnTextKey(text.x(), text.y(), text.color(), text.payload()), text);
        }
        for (DrawnText text : next.texts()) {
            texts.putIfAbsent(new DrawnTextKey(text.x(), text.y(), text.color(), text.payload()), text);
        }
        return new Result(
                blocks,
                items,
                entities.isEmpty() ? List.of() : List.copyOf(entities.values()),
                texts.isEmpty() ? List.of() : List.copyOf(texts.values()),
                next.tips().isEmpty() ? prev.tips() : next.tips(),
                Rect.union(prev.bounds(), next.bounds()),
                prev.level() != null ? prev.level() : next.level(),
                PaintEvidence.unionRegions(prev.suppressed(), next.suppressed()),
                PaintEvidence.unionRegions(prev.standard(), next.standard()),
                PaintEvidence.unionRegions(prev.rendered(), next.rendered()));
    }

    DrawnEntity mergeEntity(DrawnEntity a, DrawnEntity b) {
        DrawnEntity sized = a.w() > 0 && a.h() > 0 ? a : b;
        DrawnEntity other = sized == a ? b : a;
        if (sized.w() <= 0 || sized.h() <= 0) {
            sized = other;
        }
        Rect clip = b.clip() != null ? b.clip() : a.clip();
        boolean rendered = a.rendered() || b.rendered();
        return new DrawnEntity(sized.id(), sized.x(), sized.y(), sized.w(), sized.h(), clip, rendered);
    }

    MergedBlocks mergeCapturedBlocks(Map<BlockAndTintGetter, Map<BlockPos, BlockState>> captured) {
        Map<BlockPos, BlockState> mergedBlocks = new LinkedHashMap<>();
        BlockAndTintGetter sceneLevel = null;
        if (captured != null) {
            List<Map.Entry<BlockAndTintGetter, Map<BlockPos, BlockState>>> ordered =
                    new ArrayList<>(captured.entrySet());
            ordered.sort(
                    (a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
            for (Map.Entry<BlockAndTintGetter, Map<BlockPos, BlockState>> entry : ordered) {
                if (sceneLevel == null) {
                    sceneLevel = entry.getKey();
                }
                for (Map.Entry<BlockPos, BlockState> block : entry.getValue().entrySet()) {
                    mergedBlocks.putIfAbsent(block.getKey(), block.getValue());
                }
            }
        }
        return new MergedBlocks(mergedBlocks, sceneLevel);
    }

    List<DrawnItem> uniqueItems(List<DrawnItem> drawn) {
        if (drawn == null) {
            return List.of();
        }
        Map<DrawnKey, DrawnItem> unique = new LinkedHashMap<>();
        for (DrawnItem item : drawn) {
            unique.putIfAbsent(
                    new DrawnKey(
                            item.x(),
                            item.y(),
                            item.stack().getItem(),
                            item.stack().getTag()),
                    item);
        }
        return unique.isEmpty() ? List.of() : List.copyOf(unique.values());
    }

    List<DrawnEntity> uniqueEntities(List<DrawnEntity> drawnEntities) {
        if (drawnEntities == null) {
            return List.of();
        }
        Map<String, DrawnEntity> unique = new LinkedHashMap<>();
        for (DrawnEntity entity : drawnEntities) {
            unique.merge(entity.id(), entity, SceneMerge::mergeEntity);
        }
        return unique.isEmpty() ? List.of() : List.copyOf(unique.values());
    }

    List<DrawnText> collapseRepeatedTexts(List<DrawnText> drawnTexts) {
        if (drawnTexts == null) {
            return List.of();
        }
        Map<DrawnTextKey, List<DrawnText>> textGroups = new LinkedHashMap<>();
        List<DrawnText> uniqueTexts = new ArrayList<>();
        for (DrawnText text : drawnTexts) {
            textGroups
                    .computeIfAbsent(
                            new DrawnTextKey(0, text.y(), text.color(), text.payload()), key -> new ArrayList<>())
                    .add(text);
        }
        for (List<DrawnText> group : textGroups.values()) {
            if (group.size() >= 3) {
                uniqueTexts.add(group.getLast());
            } else {
                uniqueTexts.addAll(group);
            }
        }
        return uniqueTexts.isEmpty() ? List.of() : List.copyOf(uniqueTexts);
    }
}
