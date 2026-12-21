package team.terrafirmagreg.exporter.contract.text;

import java.util.ArrayList;
import java.util.List;

public record ConcatDecomposition(List<Part> parts) {

    public ConcatDecomposition {
        parts = List.copyOf(parts);
        if (parts.size() < 2) {
            throw new IllegalArgumentException("decomposition needs at least two parts");
        }
    }

    public DumpText toDumpText() {
        DumpText base = null;
        List<DumpText> extra = new ArrayList<>();
        for (Part part : parts) {
            DumpText node = part.key() != null ? DumpText.translate(part.key()) : DumpText.text(part.text());
            if (base == null) {
                base = node;
            } else {
                extra.add(node);
            }
        }
        if (base == null) {
            return null;
        }
        return new DumpText(base.translate(), base.text(), base.keybind(), base.with(), List.copyOf(extra));
    }

    public record Part(String key, String text) {
        public Part {
            if ((key == null) == (text == null)) {
                throw new IllegalArgumentException("part is exactly one of key or text");
            }
        }

        public static Part translate(String key) {
            return new Part(key, null);
        }

        public static Part literal(String text) {
            return new Part(null, text);
        }
    }
}
