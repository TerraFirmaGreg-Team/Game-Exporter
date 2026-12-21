package team.terrafirmagreg.exporter.contract.text;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ConcatDecomposer {

    public static final Rules DEFAULT_RULES = new Rules(2, 6, 32, 6, 512);

    private final Rules rules;

    public ConcatDecomposer() {
        this(DEFAULT_RULES);
    }

    public ConcatDecomposer(Rules rules) {
        this.rules = rules;
    }

    public ConcatDecomposition decompose(List<ConcatJournal.Entry> journal, String baked) {
        if (journal == null || journal.isEmpty() || baked == null || baked.isEmpty()) {
            return null;
        }
        List<Tile> tiles = tiles(journal, baked);
        if (tiles.isEmpty()) {
            return null;
        }
        Map<String, Candidate> structures = new LinkedHashMap<>();
        search(baked, tiles, 0, -1, new ArrayList<>(), new BitSet(baked.length()), new Stats(), structures);
        List<Candidate> maximal = new ArrayList<>();
        for (Candidate candidate : structures.values()) {
            if (acceptable(candidate) && !dominated(candidate, structures.values())) {
                maximal.add(candidate);
            }
        }
        return maximal.size() == 1 ? maximal.getFirst().structure() : null;
    }

    private boolean acceptable(Candidate candidate) {
        if (candidate.tiles() == 1
                && (candidate.singleTileLength() < rules.minSingleTileLength() || !candidate.gapped())) {
            return false;
        }
        return candidate.covered() >= rules.minCoveredChars();
    }

    private static boolean dominated(Candidate candidate, Iterable<Candidate> others) {
        for (Candidate other : others) {
            if (other == candidate
                    || other.coverage().cardinality() <= candidate.coverage().cardinality()) {
                continue;
            }
            BitSet extra = (BitSet) other.coverage().clone();
            extra.andNot(candidate.coverage());
            if (!extra.isEmpty()) {
                BitSet missing = (BitSet) candidate.coverage().clone();
                missing.andNot(other.coverage());
                if (missing.isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void search(
            String baked,
            List<Tile> tiles,
            int position,
            int minEntry,
            List<ConcatDecomposition.Part> prefix,
            BitSet coverage,
            Stats stats,
            Map<String, Candidate> structures) {
        if (structures.size() >= rules.maxTilings()) {
            return;
        }
        int remaining = baked.length() - position;
        if (!prefix.isEmpty() && remaining <= rules.maxGapLength()) {
            List<ConcatDecomposition.Part> parts = new ArrayList<>(prefix);
            boolean trailingGap = remaining > 0;
            if (trailingGap) {
                parts.add(ConcatDecomposition.Part.literal(baked.substring(position)));
            }
            if (parts.size() >= 2) {
                ConcatDecomposition structure = new ConcatDecomposition(parts);
                structures.putIfAbsent(
                        canonical(structure),
                        new Candidate(
                                structure,
                                (BitSet) coverage.clone(),
                                stats.tiles,
                                stats.singleTileLength,
                                stats.covered,
                                stats.gapped || trailingGap));
            }
        }
        int windowEnd = Math.min(baked.length(), position + rules.maxGapLength());
        for (Tile tile : tiles) {
            if (tile.entry() <= minEntry || tile.start() < position || tile.start() > windowEnd) {
                continue;
            }
            List<ConcatDecomposition.Part> parts = new ArrayList<>(prefix);
            boolean leadingGap = tile.start() > position;
            if (leadingGap) {
                parts.add(ConcatDecomposition.Part.literal(baked.substring(position, tile.start())));
            }
            parts.add(ConcatDecomposition.Part.translate(tile.key()));
            BitSet nextCoverage = (BitSet) coverage.clone();
            nextCoverage.set(tile.start(), tile.end());
            Stats next = new Stats();
            next.tiles = stats.tiles + 1;
            next.singleTileLength = stats.tiles == 0 ? tile.length() : -1;
            next.covered = stats.covered + tile.length();
            next.gapped = stats.gapped || leadingGap;
            search(baked, tiles, tile.end(), tile.entry(), parts, nextCoverage, next, structures);
            if (structures.size() >= rules.maxTilings()) {
                return;
            }
        }
    }

    private List<Tile> tiles(List<ConcatJournal.Entry> journal, String baked) {
        Map<String, String> keyByValue = new HashMap<>();
        Set<String> ambiguousValues = new HashSet<>();
        List<String> values = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        List<Integer> entries = new ArrayList<>();
        int index = 0;
        for (ConcatJournal.Entry entry : journal) {
            String key = entry.key();
            String value = entry.value();
            int position = index++;
            if (key == null
                    || key.isEmpty()
                    || value == null
                    || value.length() < rules.minTileLength()
                    || value.length() > baked.length()
                    || RenderedTemplate.looksParametric(value)) {
                continue;
            }
            String previous = keyByValue.putIfAbsent(value, key);
            if (previous != null && !previous.equals(key)) {
                ambiguousValues.add(value);
                continue;
            }
            values.add(value);
            keys.add(key);
            entries.add(position);
        }
        List<Tile> out = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            if (ambiguousValues.contains(value)) {
                continue;
            }
            String key = keys.get(i);
            int entry = entries.get(i);
            int from = 0;
            while (true) {
                int start = baked.indexOf(value, from);
                if (start < 0) {
                    break;
                }
                out.add(new Tile(start, start + value.length(), entry, key, value.length()));
                from = start + 1;
            }
        }
        out.sort((left, right) -> {
            int byStart = Integer.compare(left.start(), right.start());
            return byStart != 0 ? byStart : Integer.compare(left.end(), right.end());
        });
        return out;
    }

    private static String canonical(ConcatDecomposition structure) {
        StringBuilder out = new StringBuilder();
        for (ConcatDecomposition.Part part : structure.parts()) {
            if (part.key() != null) {
                out.append('K').append(part.key());
            } else {
                out.append('T').append(part.text());
            }
            out.append('￿');
        }
        return out.toString();
    }

    private static final class Stats {
        private int tiles;
        private int singleTileLength = -1;
        private int covered;
        private boolean gapped;
    }

    private record Candidate(
            ConcatDecomposition structure,
            BitSet coverage,
            int tiles,
            int singleTileLength,
            int covered,
            boolean gapped) {}

    private record Tile(int start, int end, int entry, String key, int length) {}

    public record Rules(
            int minTileLength, int minSingleTileLength, int maxGapLength, int minCoveredChars, int maxTilings) {}
}
