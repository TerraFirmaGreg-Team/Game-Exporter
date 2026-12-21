package team.terrafirmagreg.exporter.contract.schema;

import java.lang.reflect.Type;
import java.util.Objects;

public record DumpSchema(String id, Type type, WireShape shape) {
    public DumpSchema {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(shape, "shape");
    }

    public static DumpSchema document(String id, Type type) {
        return new DumpSchema(id, type, WireShape.DOCUMENT);
    }

    public static DumpSchema rows(String id, Type type) {
        return new DumpSchema(id, type, WireShape.NDJSON_ROWS);
    }
}
