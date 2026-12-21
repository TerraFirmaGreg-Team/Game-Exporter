package team.terrafirmagreg.exporter.dump;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.dump.io.Compression;
import team.terrafirmagreg.exporter.dump.io.DocumentCodec;
import team.terrafirmagreg.exporter.dump.io.EncodingPolicy;

class DocumentCodecTest {

    @Test
    void compressionIsExplicit() throws Exception {
        byte[] bytes = "雪\nraw".getBytes(StandardCharsets.UTF_8);
        for (Compression compression : Compression.values()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (OutputStream encoded = compression.wrap(out)) {
                encoded.write(bytes);
            }
            byte[] restored = compression == Compression.GZIP
                    ? new GZIPInputStream(new ByteArrayInputStream(out.toByteArray())).readAllBytes()
                    : out.toByteArray();
            assertArrayEquals(bytes, restored);
        }
        assertThrows(IllegalArgumentException.class, () -> Compression.parse("zip"));
        assertThrows(IllegalArgumentException.class, () -> DocumentCodec.parse("JSON"));
        assertThrows(IllegalArgumentException.class, () -> DocumentCodec.parse(""));
    }

    @Test
    void policyDefaultsAndOverridesAreExplicitAndImmutable() {
        EncodingPolicy defaults = EncodingPolicy.defaults();
        assertEquals(DocumentCodec.NDJSON, defaults.codecFor("registry/items.ndjson"));
        assertEquals(DocumentCodec.JSON, defaults.codecFor("manifest.json"));
        assertEquals(DocumentCodec.BINARY, defaults.codecFor("assets/a.webp"));
        assertEquals(Compression.GZIP, defaults.compression());
        EncodingPolicy policy = new EncodingPolicy(
                DocumentCodec.NDJSON, Map.of("registry/table.ndjson", DocumentCodec.NDJSON), Compression.NONE);
        assertEquals(DocumentCodec.NDJSON, policy.codecFor("registry/table.ndjson"));
        assertEquals(DocumentCodec.JSON, policy.codecFor("manifest.json"));
        assertEquals(DocumentCodec.NDJSON, policy.codecFor("registry/items.ndjson"));
        assertThrows(
                UnsupportedOperationException.class, () -> policy.overrides().clear());
        for (String path :
                new String[] {"", "/a.ndjson", "../a.ndjson", "a/../b.ndjson", "a\\b.ndjson", "C:/a.ndjson"}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new EncodingPolicy(
                            DocumentCodec.NDJSON, Map.of(path, DocumentCodec.NDJSON), Compression.GZIP));
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> new EncodingPolicy(DocumentCodec.JSON, Map.of(), Compression.GZIP));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EncodingPolicy(DocumentCodec.BINARY, Map.of(), Compression.GZIP));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EncodingPolicy(
                        DocumentCodec.NDJSON, Map.of("a.webp", DocumentCodec.NDJSON), Compression.GZIP));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EncodingPolicy(
                        DocumentCodec.NDJSON, Map.of("a.json", DocumentCodec.NDJSON), Compression.GZIP));
    }
}
