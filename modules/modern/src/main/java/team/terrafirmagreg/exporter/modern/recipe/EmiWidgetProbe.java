package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.Widget;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import lombok.experimental.UtilityClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.Interaction;

@UtilityClass
class EmiWidgetProbe {
    private static final int PROBE_STEP = 2;
    private static final int PROBE_GATE_STEP = 8;
    private static final int PROBE_CELL_BUDGET = 32768;
    private static final int PROBE_MIN_REGION = 10;
    private static final int PROBE_MAX_REGION = 40;
    private static final int PROBE_MAX_WIDTH = 512;
    private static final int PROBE_MAX_HEIGHT = 2048;
    private static final int SLOT_PITCH = 18;

    private record ProbeRegion(int x, int y, int w, int h) {}

    record Sig(Class<?> cls, int w, int h) {}

    record Candidate(EmiIngredient stack, String role, List<Sig> sig) {}

    static List<CardWidget> probe(Widget widget, List<Candidate> candidates) {
        Bounds vb = widget.getBounds();
        if (vb == null
                || vb.empty()
                || vb.width() < PROBE_MIN_REGION
                || vb.height() < PROBE_MIN_REGION
                || vb.width() > PROBE_MAX_WIDTH
                || vb.height() > PROBE_MAX_HEIGHT) {
            return List.of();
        }
        if (!anyTooltip(widget, vb)) {
            return List.of();
        }
        ScanGrid grid = scanGrid(widget, vb);
        List<ProbeRegion> regions = new ArrayList<>();
        Map<ProbeRegion, ProbeRegion> rawOf = new IdentityHashMap<>();
        boolean[] seen = new boolean[grid.gw() * grid.gh()];
        IntFunction<List<Sig>> sigAt = memoizedSignatures(grid);
        for (int i = 0; i < grid.hits().length; i++) {
            if (!grid.hits()[i] || seen[i]) {
                continue;
            }
            GridFlood.Region region = GridFlood.flood(grid.hits(), seen, i, grid.gw(), grid.gh(), sigAt::apply);
            int w = region.w() * grid.step();
            int h = region.h() * grid.step();
            if (w < PROBE_MIN_REGION || h < PROBE_MIN_REGION) {
                continue;
            }
            ProbeRegion raw =
                    new ProbeRegion(vb.x() + region.minX() * grid.step(), vb.y() + region.minY() * grid.step(), w, h);
            boolean tilesX = w > PROBE_MAX_REGION || cellMultiple(w);
            boolean tilesY = h > PROBE_MAX_REGION || cellMultiple(h);
            if (tilesX || tilesY) {
                int before = regions.size();
                splitIntoSlotPitchTiles(
                        regions,
                        vb,
                        region.minX(),
                        region.minY(),
                        region.maxX(),
                        region.maxY(),
                        grid.step(),
                        tilesX,
                        tilesY);
                for (int j = before; j < regions.size(); j++) {
                    rawOf.put(regions.get(j), raw);
                }
                continue;
            }
            regions.add(raw);
            rawOf.put(raw, raw);
        }
        if (regions.isEmpty()) {
            return List.of();
        }
        List<Match> matches = matchCandidates(widget, regions, candidates);
        List<CardWidget> out = new ArrayList<>();
        IdentityHashMap<ProbeRegion, Boolean> regionUsed = assignMatches(matches, candidates, out);
        appendUnmatchedTips(widget, regions, rawOf, regionUsed, out);
        return out;
    }

    private record ScanGrid(
            int step, int gw, int gh, boolean[] hits, List<ClientTooltipComponent>[] tips, List<Sig>[] sigs) {}

    private record Match(ProbeRegion region, int candidate, int score) {}

    @SuppressWarnings("unchecked")
    private static ScanGrid scanGrid(Widget widget, Bounds vb) {
        int step = PROBE_STEP;
        while (((vb.width() + step - 1) / step) * ((vb.height() + step - 1) / step) > PROBE_CELL_BUDGET) {
            step *= 2;
        }
        int gw = (vb.width() + step - 1) / step;
        int gh = (vb.height() + step - 1) / step;
        boolean[] hits = new boolean[gw * gh];
        List<ClientTooltipComponent>[] tips = (List<ClientTooltipComponent>[]) new List<?>[gw * gh];
        List<Sig>[] sigs = (List<Sig>[]) new List<?>[gw * gh];
        for (int gy = 0; gy < gh; gy++) {
            for (int gx = 0; gx < gw; gx++) {
                int px = vb.x() + gx * step;
                int py = vb.y() + gy * step;
                List<ClientTooltipComponent> tooltip = TooltipGuard.call(() -> widget.getTooltip(px, py));
                tips[gy * gw + gx] = tooltip;
                hits[gy * gw + gx] = tooltip != null && !tooltip.isEmpty();
            }
        }
        return new ScanGrid(step, gw, gh, hits, tips, sigs);
    }

    private static IntFunction<List<Sig>> memoizedSignatures(ScanGrid grid) {
        return i -> {
            List<Sig>[] sigs = grid.sigs();
            List<Sig> sig = sigs[i];
            if (sig == null) {
                sig = signature(grid.tips()[i]);
                sigs[i] = sig;
            }
            return sig;
        };
    }

    private static List<Match> matchCandidates(Widget widget, List<ProbeRegion> regions, List<Candidate> candidates) {
        List<Match> matches = new ArrayList<>();
        for (ProbeRegion region : regions) {
            List<Sig> rsig = signature(TooltipGuard.call(
                    () -> widget.getTooltip(region.x() + region.w() / 2, region.y() + region.h() / 2)));
            if (rsig.isEmpty()) {
                continue;
            }
            for (int c = 0; c < candidates.size(); c++) {
                List<Sig> csig = candidates.get(c).sig();
                int score = 0;
                while (score < csig.size()
                        && score < rsig.size()
                        && csig.get(score).equals(rsig.get(score))) {
                    score++;
                }
                int need = Math.min(csig.size(), rsig.size());
                if (score >= Math.min(2, need)) {
                    matches.add(new Match(region, c, score));
                }
            }
        }
        matches.sort((a, b) -> Integer.compare(b.score(), a.score()));
        return matches;
    }

    private static IdentityHashMap<ProbeRegion, Boolean> assignMatches(
            List<Match> matches, List<Candidate> candidates, List<CardWidget> out) {
        boolean[] candUsed = new boolean[candidates.size()];
        IdentityHashMap<ProbeRegion, Boolean> regionUsed = new IdentityHashMap<>();
        for (Match m : matches) {
            if (candUsed[m.candidate()] || regionUsed.containsKey(m.region())) {
                continue;
            }
            candUsed[m.candidate()] = true;
            regionUsed.put(m.region(), Boolean.TRUE);
            EmiIngredient stack = candidates.get(m.candidate()).stack();
            String id = EmiRecipeSource.stackId(stack);
            if (id == null) {
                continue;
            }
            Interaction interaction = new Interaction(
                    EmiStackKinds.kind(stack),
                    id,
                    Math.max(1, (int) stack.getAmount()),
                    EmiStackKinds.chance(stack),
                    EmiSlotInteraction.alternatives(stack, id));
            ProbeRegion r = m.region();
            out.add(new CardWidget(
                    r.x(), r.y(), r.w(), r.h(), candidates.get(m.candidate()).role(), interaction));
        }
        return regionUsed;
    }

    private static void appendUnmatchedTips(
            Widget widget,
            List<ProbeRegion> regions,
            Map<ProbeRegion, ProbeRegion> rawOf,
            IdentityHashMap<ProbeRegion, Boolean> regionUsed,
            List<CardWidget> out) {
        IdentityHashMap<ProbeRegion, List<ProbeRegion>> unmatched = new IdentityHashMap<>();
        List<ProbeRegion> raws = new ArrayList<>();
        for (ProbeRegion region : regions) {
            if (regionUsed.containsKey(region)) {
                continue;
            }
            ProbeRegion raw = rawOf.get(region);
            if (raw == null) {
                continue;
            }
            List<ProbeRegion> group = unmatched.get(raw);
            if (group == null) {
                group = new ArrayList<>();
                unmatched.put(raw, group);
                raws.add(raw);
            }
            group.add(region);
        }
        for (ProbeRegion raw : raws) {
            emitMergedTips(widget, unmatched.get(raw), out);
        }
    }

    private static void emitMergedTips(Widget widget, List<ProbeRegion> tiles, List<CardWidget> out) {
        Map<List<DumpText>, int[]> boxes = new LinkedHashMap<>();
        for (ProbeRegion tile : tiles) {
            EmiTextLines.TooltipData tip =
                    EmiTextLines.tooltipData(widget, new Bounds(tile.x(), tile.y(), tile.w(), tile.h()));
            if (tip.components().isEmpty()) {
                continue;
            }
            int[] box = boxes.computeIfAbsent(tip.components(), k ->
                    new int[] {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE});
            box[0] = Math.min(box[0], tile.x());
            box[1] = Math.min(box[1], tile.y());
            box[2] = Math.max(box[2], tile.x() + tile.w());
            box[3] = Math.max(box[3], tile.y() + tile.h());
        }
        for (Map.Entry<List<DumpText>, int[]> e : boxes.entrySet()) {
            int[] b = e.getValue();
            out.add(CardWidget.tip(b[0], b[1], b[2] - b[0], b[3] - b[1], e.getKey()));
        }
    }

    static void appendCandidates(List<Candidate> out, List<? extends EmiIngredient> stacks, String role) {
        if (stacks == null) {
            return;
        }
        for (EmiIngredient stack : stacks) {
            if (stack == null || stack.isEmpty() || EmiRecipeSource.stackId(stack) == null) {
                continue;
            }
            List<Sig> sig = signature(TooltipGuard.call(stack::getTooltip));
            if (!sig.isEmpty()) {
                out.add(new Candidate(stack, role, sig));
            }
        }
    }

    private static void splitIntoSlotPitchTiles(
            List<ProbeRegion> regions,
            Bounds vb,
            int minX,
            int minY,
            int maxX,
            int maxY,
            int step,
            boolean tilesX,
            boolean tilesY) {
        int tileStep = Math.max(1, SLOT_PITCH / step);
        int stepX = tilesX ? tileStep : maxX - minX + 1;
        int stepY = tilesY ? tileStep : maxY - minY + 1;
        for (int ty = minY; ty <= maxY; ty += stepY) {
            for (int tx = minX; tx <= maxX; tx += stepX) {
                regions.add(new ProbeRegion(
                        vb.x() + tx * step,
                        vb.y() + ty * step,
                        tilesX ? Math.min(SLOT_PITCH, (maxX - tx + 1) * step) : (maxX - tx + 1) * step,
                        tilesY ? Math.min(SLOT_PITCH, (maxY - ty + 1) * step) : (maxY - ty + 1) * step));
            }
        }
    }

    private static boolean cellMultiple(int size) {
        if (size <= SLOT_PITCH + PROBE_STEP * 2) {
            return false;
        }
        int mod = size % SLOT_PITCH;
        return mod <= PROBE_STEP * 2 || mod >= SLOT_PITCH - PROBE_STEP * 2;
    }

    private static boolean anyTooltip(Widget widget, Bounds vb) {
        for (int y = vb.y(); y < vb.y() + vb.height(); y += PROBE_GATE_STEP) {
            for (int x = vb.x(); x < vb.x() + vb.width(); x += PROBE_GATE_STEP) {
                int px = x;
                int py = y;
                if (!TooltipGuard.call(() -> widget.getTooltip(px, py)).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    static List<Sig> signature(List<ClientTooltipComponent> components) {
        if (components == null || components.isEmpty()) {
            return List.of();
        }
        var font = Minecraft.getInstance().font;
        List<Sig> sig = new ArrayList<>(components.size());
        for (ClientTooltipComponent component : components) {
            if (component == null) {
                continue;
            }
            sig.add(new Sig(component.getClass(), component.getWidth(font), component.getHeight()));
        }
        return sig;
    }
}
