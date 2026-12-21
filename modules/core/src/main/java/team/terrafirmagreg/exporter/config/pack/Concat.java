package team.terrafirmagreg.exporter.config.pack;

import team.terrafirmagreg.exporter.contract.text.ConcatDecomposer;
import team.terrafirmagreg.exporter.contract.text.ConcatJournal;
import team.terrafirmagreg.exporter.contract.text.ConcatOptions;
import team.terrafirmagreg.konf.ConfigView;
import team.terrafirmagreg.konf.value.ConfigValue;

public final class Concat {
    public ConfigValue<Integer> minTileLength;
    public ConfigValue<Integer> minSingleTileLength;
    public ConfigValue<Integer> maxGapLength;
    public ConfigValue<Integer> minCoveredChars;
    public ConfigValue<Integer> maxTilings;
    public ConfigValue<Integer> journalCapacity;

    public void bind(ConfigView cfg) {
        ConcatDecomposer.Rules defaults = ConcatDecomposer.DEFAULT_RULES;
        minTileLength = cfg.value("minTileLength", defaults.minTileLength()).validate(v -> v != null && v >= 1);
        minSingleTileLength =
                cfg.value("minSingleTileLength", defaults.minSingleTileLength()).validate(v -> v != null && v >= 0);
        maxGapLength = cfg.value("maxGapLength", defaults.maxGapLength()).validate(v -> v != null && v >= 0);
        minCoveredChars =
                cfg.value("minCoveredChars", defaults.minCoveredChars()).validate(v -> v != null && v >= 1);
        maxTilings = cfg.value("maxTilings", defaults.maxTilings()).validate(v -> v != null && v >= 1);
        journalCapacity = cfg.value("journalCapacity", ConcatJournal.DEFAULT_CAPACITY)
                .validate(v -> v != null && v >= ConcatJournal.DEFAULT_CAPACITY && v <= ConcatJournal.MAX_CAPACITY);
    }

    public ConcatOptions toOptions() {
        return new ConcatOptions(
                new ConcatDecomposer.Rules(
                        minTileLength.get(),
                        minSingleTileLength.get(),
                        maxGapLength.get(),
                        minCoveredChars.get(),
                        maxTilings.get()),
                journalCapacity.get());
    }
}
