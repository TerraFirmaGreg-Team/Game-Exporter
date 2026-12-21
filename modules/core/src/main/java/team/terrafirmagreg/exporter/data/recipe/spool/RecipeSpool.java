package team.terrafirmagreg.exporter.data.recipe.spool;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import team.terrafirmagreg.exporter.dump.DumpFiles;

public final class RecipeSpool implements AutoCloseable {
    static final int DEFAULT_MAX_OPEN_STREAMS = 64;

    private final Path root;
    private final int maxOpenStreams;
    private final Map<String, OutputStream> streams = new LinkedHashMap<>(16, 0.75f, true);
    private boolean closed;

    private RecipeSpool(Path root, int maxOpenStreams) {
        this.root = root;
        this.maxOpenStreams = maxOpenStreams;
    }

    public static RecipeSpool open(Path root) throws IOException {
        return open(root, DEFAULT_MAX_OPEN_STREAMS);
    }

    public static RecipeSpool open(Path root, int maxOpenStreams) throws IOException {
        if (maxOpenStreams < 1) {
            throw new IllegalArgumentException("maxOpenStreams must be positive");
        }
        if (Files.isDirectory(root)) {
            DumpFiles.deleteRecursively(root);
        }
        Files.createDirectories(root);
        return new RecipeSpool(root, maxOpenStreams);
    }

    public Path root() {
        return root;
    }

    public void write(String partition, byte[] key, byte[] meta, byte[] entry) throws IOException {
        OutputStream out = stream(partition);
        writeVarint(out, key.length);
        out.write(key);
        writeVarint(out, meta.length);
        out.write(meta);
        writeVarint(out, entry.length);
        out.write(entry);
    }

    private OutputStream stream(String partition) throws IOException {
        OutputStream out = streams.get(partition);
        if (out != null) {
            return out;
        }
        if (streams.size() >= maxOpenStreams) {
            evictEldest();
        }
        Path file = file(partition);
        Files.createDirectories(file.getParent());
        out = new BufferedOutputStream(
                Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND), 65536);
        streams.put(partition, out);
        return out;
    }

    private void evictEldest() throws IOException {
        var iterator = streams.entrySet().iterator();
        if (!iterator.hasNext()) {
            return;
        }
        iterator.next().getValue().close();
        iterator.remove();
    }

    private Path file(String partition) {
        Path file = root;
        for (String segment : partition.split("/")) {
            file = file.resolve(segment);
        }
        return file.resolveSibling(file.getFileName() + ".spool");
    }

    public List<String> partitions() throws IOException {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        try (var walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().endsWith(".spool"))
                    .forEach(file -> {
                        String relative = root.relativize(file).toString().replace('\\', '/');
                        out.add(relative.substring(0, relative.length() - ".spool".length()));
                    });
        }
        return out;
    }

    public List<SpooledRecord> read(String partition) throws IOException {
        Path file = file(partition);
        List<SpooledRecord> records = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return records;
        }
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file), 65536)) {
            while (true) {
                int first = in.read();
                if (first < 0) {
                    break;
                }
                int keyLen = readVarint(in, first);
                byte[] key = in.readNBytes(keyLen);
                int metaLen = readVarint(in);
                byte[] meta = in.readNBytes(metaLen);
                int entryLen = readVarint(in);
                byte[] entry = in.readNBytes(entryLen);
                if (key.length != keyLen || meta.length != metaLen || entry.length != entryLen) {
                    throw new EOFException("Truncated spool record in " + file);
                }
                records.add(new SpooledRecord(key, meta, entry));
            }
        }
        return records;
    }

    public void delete() throws IOException {
        close();
        DumpFiles.deleteRecursively(root);
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        IOException failure = null;
        for (OutputStream out : streams.values()) {
            try {
                out.close();
            } catch (IOException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        streams.clear();
        if (failure != null) {
            throw failure;
        }
    }

    private static void writeVarint(OutputStream out, int value) throws IOException {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    private static int readVarint(InputStream in) throws IOException {
        int first = in.read();
        if (first < 0) {
            throw new EOFException("Truncated varint");
        }
        return readVarint(in, first);
    }

    private static int readVarint(InputStream in, int first) throws IOException {
        int result = 0;
        int shift = 0;
        int b = first;
        while (true) {
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
            if (shift > 28) {
                throw new IOException("Varint too long");
            }
            b = in.read();
            if (b < 0) {
                throw new EOFException("Truncated varint");
            }
        }
    }

    public record SpooledRecord(byte[] key, byte[] meta, byte[] entry) {}
}
