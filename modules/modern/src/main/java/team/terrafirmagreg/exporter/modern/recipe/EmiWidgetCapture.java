package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.widget.*;
import dev.emi.emi.api.widget.Widget;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import team.terrafirmagreg.exporter.contract.text.ConcatRecovery;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.Interaction;
import team.terrafirmagreg.exporter.modern.mixin.EmiAnimatedTextureAccessor;
import team.terrafirmagreg.exporter.modern.mixin.EmiTextWidgetAccessor;
import team.terrafirmagreg.exporter.modern.mixin.EmiTextureWidgetAccessor;
import team.terrafirmagreg.exporter.modern.text.DumpTexts;
import team.terrafirmagreg.exporter.util.ExportLog;

@UtilityClass
class EmiWidgetCapture {

    private static final ExportLog.WarnCap WARN = ExportLog.warnCapped(10);

    public static Result capture(EmiRecipe recipe, long concatFrom) {
        try (ConcatRecovery.Context _ = ConcatRecovery.openAt(concatFrom)) {
            return captureScoped(recipe);
        }
    }

    private static Result captureScoped(EmiRecipe recipe) {
        try {
            CapturingWidgetHolder holder =
                    new CapturingWidgetHolder(recipe.getDisplayWidth(), recipe.getDisplayHeight());
            synchronized (WidgetTreeLock.LOCK) {
                recipe.addWidgets(holder);
            }
            List<CardWidget> out = new ArrayList<>();
            List<EmiWidgetProbe.Candidate> candidates = null;
            for (Widget widget : holder.widgets()) {
                CardWidget row = serializeWidget(recipe, widget, holder.extras());
                if (row != null) {
                    out.add(row);
                    continue;
                }
                if (candidates == null) {
                    candidates = new ArrayList<>();
                    EmiWidgetProbe.appendCandidates(candidates, recipe.getInputs(), "input");
                    EmiWidgetProbe.appendCandidates(candidates, recipe.getOutputs(), "output");
                    EmiWidgetProbe.appendCandidates(candidates, recipe.getCatalysts(), "catalyst");
                }
                List<CardWidget> probed = candidates.isEmpty() ? List.of() : EmiWidgetProbe.probe(widget, candidates);
                out.addAll(probed);
            }
            return new Result(List.copyOf(out), List.copyOf(holder.widgets()));
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            WARN.warn("widget capture failed for {}: {}", describe(recipe), t.toString());
            return new Result(List.of(), List.of());
        }
    }

    private static String describe(EmiRecipe recipe) {
        if (recipe == null) {
            return "?";
        }
        String name = recipe.getClass().getName();
        try {
            EmiRecipeCategory category = recipe.getCategory();
            ResourceLocation id = category == null ? null : category.getId();
            return name + " category=" + (id != null ? id : String.valueOf(category));
        } catch (Throwable t) {
            return name;
        }
    }

    private static CardWidget serializeWidget(
            EmiRecipe recipe, Widget widget, Map<Widget, CapturingWidgetHolder.Extra> extras) {
        Bounds bounds = widget.getBounds();
        if (bounds == null || bounds.empty()) {
            return null;
        }
        if (widget instanceof SlotWidget slot) {
            Interaction interaction = EmiSlotInteraction.interaction(slot);
            if (interaction == null) {
                return null;
            }
            return new CardWidget(
                    bounds.x(),
                    bounds.y(),
                    bounds.width() == 0 ? 16 : bounds.width(),
                    bounds.height() == 0 ? 16 : bounds.height(),
                    EmiSlotInteraction.inferRole(recipe, slot),
                    interaction);
        }
        CapturingWidgetHolder.Extra extra = extras.get(widget);
        List<DumpText> tooltipComponents =
                EmiTextLines.tooltipData(widget, bounds).components();
        if (widget instanceof TextureWidget texture) {
            EmiTextureWidgetAccessor access = (EmiTextureWidgetAccessor) texture;
            ResourceLocation id = access.gameExporter$texture();
            if (id == null) {
                return null;
            }
            Integer time = null;
            Boolean horizontal = null;
            Boolean endToStart = null;
            Boolean fullToEmpty = null;
            if (texture instanceof AnimatedTextureWidget) {
                EmiAnimatedTextureAccessor animated = (EmiAnimatedTextureAccessor) texture;
                time = animated.gameExporter$time();
                horizontal = animated.gameExporter$horizontal();
                endToStart = animated.gameExporter$endToStart();
                fullToEmpty = animated.gameExporter$fullToEmpty();
            }
            return CardWidget.texture(
                    bounds.x(),
                    bounds.y(),
                    bounds.width(),
                    bounds.height(),
                    id.toString(),
                    access.gameExporter$u(),
                    access.gameExporter$v(),
                    access.gameExporter$regionWidth(),
                    access.gameExporter$regionHeight(),
                    time,
                    horizontal,
                    endToStart,
                    fullToEmpty,
                    access.gameExporter$textureWidth(),
                    access.gameExporter$textureHeight(),
                    tooltipComponents);
        }
        if (widget instanceof TextWidget text) {
            FormattedCharSequence seq = ((EmiTextWidgetAccessor) text).gameExporter$text();
            String value = EmiTextLines.formattedToString(seq);
            DumpText component = extra == null ? null : extra.component();
            if (component == null) {
                Component source = DumpTexts.componentOf(seq);
                if (source != null) {
                    component = DumpTexts.ofStyled(source);
                }
            }
            if (component == null) {
                component = DumpTexts.translatedOrNull(value);
            }
            Integer color = extra == null ? null : extra.color();
            if (value == null && tooltipComponents.isEmpty() && component == null) {
                return null;
            }
            return CardWidget.text(
                    bounds.x(),
                    bounds.y(),
                    bounds.width(),
                    bounds.height(),
                    value,
                    component,
                    color,
                    ((EmiTextWidgetAccessor) text).gameExporter$shadow(),
                    tooltipComponents);
        }
        return null;
    }

    record Result(List<CardWidget> dumpWidgets, List<Widget> emiWidgets) {}
}
