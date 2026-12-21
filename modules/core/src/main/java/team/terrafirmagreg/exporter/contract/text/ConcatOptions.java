package team.terrafirmagreg.exporter.contract.text;

public record ConcatOptions(ConcatDecomposer.Rules rules, int journalCapacity) {

    public static final ConcatOptions DEFAULT =
            new ConcatOptions(ConcatDecomposer.DEFAULT_RULES, ConcatJournal.DEFAULT_CAPACITY);

    public ConcatOptions {
        rules = rules == null ? ConcatDecomposer.DEFAULT_RULES : rules;
        if (journalCapacity < 1 || journalCapacity > ConcatJournal.MAX_CAPACITY) {
            throw new IllegalArgumentException(
                    "journalCapacity outside 1.." + ConcatJournal.MAX_CAPACITY + ": " + journalCapacity);
        }
    }
}
