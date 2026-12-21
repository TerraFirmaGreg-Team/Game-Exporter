package team.terrafirmagreg.exporter.assets.lang;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.text.DisplayFill;
import team.terrafirmagreg.exporter.contract.text.DumpText;

class LangAssemblerTest {

    @Test
    void untranslatedDisplayFillSkipsMissingLocaleEntry() {
        String key = "item.test.example";
        DisplayFill fill = new DisplayFill("test", key, DumpText.text("Example Name"));

        LangSnapshot snapshot = LangAssembler.applyDisplayFills(
                LangSnapshot.empty(), List.of(fill), Map.of(), "test_locale", Map.of(key, "Example Name"));

        assertFalse(snapshot.strings().containsKey(key));
    }

    @Test
    void keyReferenceLocaleEntryDoesNotCountAsUntranslatedFallback() {
        String key = "item.test.example";
        DisplayFill fill = new DisplayFill("test", key, DumpText.text("Example Name"));

        LangSnapshot snapshot = LangAssembler.applyDisplayFills(
                LangSnapshot.of(Map.of(key, "test.source.example")),
                List.of(fill),
                Map.of(),
                "test_locale",
                Map.of(key, "Example Name"));

        assertEquals("Example Name", snapshot.strings().get(key));
    }
}
