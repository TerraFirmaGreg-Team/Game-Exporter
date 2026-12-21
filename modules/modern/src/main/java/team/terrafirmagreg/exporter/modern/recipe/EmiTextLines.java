package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.Widget;
import java.util.ArrayList;
import java.util.List;
import lombok.experimental.UtilityClass;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.FormattedCharSequence;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.modern.mixin.ClientTextTooltipAccessor;
import team.terrafirmagreg.exporter.modern.text.DumpTexts;

@UtilityClass
class EmiTextLines {

    record TooltipData(List<DumpText> components) {
        static final TooltipData EMPTY = new TooltipData(List.of());

        boolean empty() {
            return components.isEmpty();
        }
    }

    static TooltipData tooltipData(Widget widget, Bounds bounds) {
        List<ClientTooltipComponent> tips;
        try {
            tips = TooltipGuard.call(
                    () -> widget.getTooltip(bounds.x() + bounds.width() / 2, bounds.y() + bounds.height() / 2));
        } catch (Throwable t) {
            return TooltipData.EMPTY;
        }
        return tooltipData(tips);
    }

    static TooltipData tooltipData(List<ClientTooltipComponent> tips) {
        if (tips == null || tips.isEmpty()) {
            return TooltipData.EMPTY;
        }
        List<DumpText> components = new ArrayList<>(tips.size());
        for (ClientTooltipComponent component : tips) {
            if (component instanceof ClientTextTooltip text) {
                FormattedCharSequence seq = ((ClientTextTooltipAccessor) text).gameExporter$text();
                DumpText node = DumpTexts.sequenceOrComponent(seq);
                if (node != null) {
                    components.add(node);
                }
            }
        }
        return new TooltipData(components.isEmpty() ? List.of() : List.copyOf(components));
    }

    static String formattedToString(FormattedCharSequence text) {
        if (text == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        text.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        String out = sb.toString();
        return out.isBlank() ? null : out;
    }
}
