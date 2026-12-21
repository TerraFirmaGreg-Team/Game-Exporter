package team.terrafirmagreg.exporter.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.contract.dto.storage.ArtifactDescriptor;
import team.terrafirmagreg.exporter.contract.dto.storage.ObjectsIndex;
import team.terrafirmagreg.exporter.contract.dto.storage.PublishedSnapshot;
import team.terrafirmagreg.exporter.contract.dto.storage.VersionsIndex;
import team.terrafirmagreg.exporter.dump.DumpFiles;
import team.terrafirmagreg.exporter.dump.io.Compression;
import team.terrafirmagreg.exporter.dump.io.DocumentCodec;
import team.terrafirmagreg.exporter.dump.io.DumpHashes;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.EncodingPolicy;
import team.terrafirmagreg.exporter.storage.StorageTarget.StoredValue;
import team.terrafirmagreg.exporter.util.ExportLog;
import team.terrafirmagreg.exporter.util.VersionOrder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

@UtilityClass
public class StorageSync {
    public static final String VERSIONS = "versions.json";
    public static final String OBJECTS_INDEX = "objects.json";
    private static final String CACHE_OBJECT = "public, max-age=31536000, immutable";
    private static final String CACHE_RESOLVER = "public, max-age=60";
    private static final int CAS_ATTEMPTS = 8;

    public record Stats(
            int uploaded, int skipped, int deleted, long bytes, String revision, String index, boolean latest) {}

    private record Entry(Path source, String key, boolean gzip, String contentType) {}

    public static Stats sync(StorageTarget target, StorageJob job) throws IOException {
        verifyPackVersion(job);
        StorageOptions options = job.options();
        EncodingPolicy policy = options.encoding();
        String packPrefix = job.packPrefix();
        String segmentPrefix = job.segmentPrefix();

        Map<String, Path> sources = collectSources(job, policy);

        Encoded encoded = encodeAll(sources, policy);
        String revision = DumpHashes.sha256(DumpJson.toCanonicalJsonBytes(encoded.artifacts()));
        String snapshotPrefix = segmentPrefix + "revisions/" + revision + "/";
        String indexKey = snapshotPrefix + OBJECTS_INDEX + ".gz";

        Map<String, String> index = new TreeMap<>();
        List<Entry> plan = new ArrayList<>(sources.size());
        for (Map.Entry<String, Path> source : sources.entrySet()) {
            String rel = source.getKey();
            ArtifactDescriptor artifact = encoded.artifacts().get(rel);
            boolean gzip = artifact.compression() == ArtifactDescriptor.Compression.GZIP;
            String key = payloadKey(packPrefix, snapshotPrefix, rel, artifact, options.dedup());
            index.put(rel, key);
            plan.add(new Entry(encoded.files().get(rel), key, gzip, mediaType(key, artifact.codec())));
        }

        Set<String> existing = new TreeSet<>(target.listKeys(snapshotPrefix));
        if (options.dedup()) {
            existing.addAll(target.listKeys(packPrefix + "objects/"));
        }

        UploadStats objects = uploadObjects(target, plan, existing, options);
        int uploaded = objects.uploaded();
        int skipped = objects.skipped();

        if (existing.contains(indexKey)) {
            skipped++;
        } else {
            ObjectsIndex objectsIndex = new ObjectsIndex(index);
            putWithRetry(target, indexKey, gzip(DumpJson.toCanonicalJsonBytes(objectsIndex)), "application/json");
            uploaded++;
        }

        VersionsIndex merged = publishPointer(target, job, revision, indexKey);
        uploaded++;

        int deleted = 0;
        if (options.delete()) {
            deleted = pruneStale(target, packPrefix, job.segment(), revision, indexKey, merged);
        }

        String latest = merged.latest() != null
                ? merged.latest()
                : merged.versions().isEmpty() ? null : merged.versions().getFirst();
        return new Stats(
                uploaded,
                skipped,
                deleted,
                objects.bytes(),
                revision,
                indexKey,
                job.segment().equals(latest));
    }

    private record Encoded(Map<String, Path> files, Map<String, ArtifactDescriptor> artifacts) {}

    private record UploadStats(int uploaded, int skipped, long bytes) {}

    private static void verifyPackVersion(StorageJob job) throws IOException {
        Path manifest = job.root().resolve("manifest.json");
        if (!Files.isRegularFile(manifest)) {
            throw new IOException("Dump manifest missing: " + manifest);
        }
        JsonNode tree;
        try {
            tree = DumpJson.readTree(manifest);
        } catch (IOException e) {
            throw new IOException("Dump manifest is not valid JSON: " + manifest, e);
        }
        JsonNode versionNode = tree.path("pack").path("version");
        if (!versionNode.isMissingNode() && !versionNode.isNull() && !versionNode.isString()) {
            throw new IOException("Dump manifest pack.version must be a string: " + manifest);
        }
        String version = versionNode.isString() ? versionNode.asString().trim() : null;
        String manifestSegment = version == null || version.isBlank() ? "latest" : version;
        if (job.segment().equals(manifestSegment)) {
            return;
        }
        String shown = version == null || version.isBlank() ? "<blank>" : version;
        String message =
                "Dump pack.version mismatch: manifest pack.version=" + shown + ", publish segment=" + job.segment();
        if (!job.options().allowVersionMismatch()) {
            throw new PackVersionMismatchException(message);
        }
        ExportLog.warn("{} (storage.allowVersionMismatch=true)", message);
    }

    private static Map<String, Path> collectSources(StorageJob job, EncodingPolicy policy) throws IOException {
        Map<String, Path> sources = new TreeMap<>();
        for (Path file : walkFiles(job.root())) {
            String rel = relativize(job.root(), file);
            if (rel != null) {
                sources.put(rel, file);
            }
        }
        Set<String> unmatched = new TreeSet<>(policy.overrides().keySet());
        unmatched.removeAll(sources.keySet());
        if (!unmatched.isEmpty()) {
            throw new IOException("storage.tableCodecs paths not present in dump: " + unmatched);
        }
        return sources;
    }

    private static Encoded encodeAll(Map<String, Path> sources, EncodingPolicy policy) throws IOException {
        Map<String, ArtifactDescriptor> artifacts = new TreeMap<>();
        Map<String, Path> encoded = new TreeMap<>();
        for (Map.Entry<String, Path> source : sources.entrySet()) {
            String rel = source.getKey();
            DocumentCodec codec = policy.codecFor(rel);
            Compression compression = codec == DocumentCodec.BINARY ? Compression.NONE : policy.compression();
            Path raw = source.getValue();
            encoded.put(rel, raw);
            artifacts.put(
                    rel,
                    new ArtifactDescriptor(
                            DumpHashes.sha256(raw), Files.size(raw), toDtoCodec(codec), toDtoCompression(compression)));
        }
        return new Encoded(encoded, artifacts);
    }

    private static UploadStats uploadObjects(
            StorageTarget target, List<Entry> plan, Set<String> existing, StorageOptions options) throws IOException {
        AtomicInteger uploaded = new AtomicInteger();
        AtomicInteger skipped = new AtomicInteger();
        AtomicInteger bytes = new AtomicInteger();
        try (ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, options.concurrency()))) {
            List<Future<?>> futures = new ArrayList<>(plan.size());
            for (Entry entry : plan) {
                if (existing.contains(entry.key())) {
                    skipped.incrementAndGet();
                    continue;
                }
                futures.add(pool.submit(() -> {
                    try {
                        byte[] raw = Files.readAllBytes(entry.source());
                        byte[] payload = entry.gzip() ? gzip(raw) : raw;
                        putWithRetry(target, entry.key(), payload, entry.contentType());
                        uploaded.incrementAndGet();
                        bytes.addAndGet(payload.length);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }));
            }
            joinAll(futures);
        }
        return new UploadStats(uploaded.get(), skipped.get(), bytes.get());
    }

    private static int pruneStale(
            StorageTarget target,
            String packPrefix,
            String segment,
            String revision,
            String indexKey,
            VersionsIndex merged)
            throws IOException {
        int deleted = 0;
        String segmentPrefix = packPrefix + segment + "/";
        String revisionsPrefix = segmentPrefix + "revisions/";
        for (String key : target.listKeys(segmentPrefix)) {
            if (!key.startsWith(revisionsPrefix)) {
                target.delete(key);
                deleted++;
            }
        }
        LiveKeys live = liveKeys(target, packPrefix, segment, revision, indexKey, merged);
        if (live != null) {
            for (String key : target.listKeys(revisionsPrefix)) {
                String rest = key.substring(revisionsPrefix.length());
                int slash = rest.indexOf('/');
                if (slash < 0) {
                    continue;
                }
                if (!live.revisions().contains(rest.substring(0, slash))) {
                    target.delete(key);
                    deleted++;
                }
            }
            for (String key : target.listKeys(packPrefix + "objects/")) {
                if (!live.objects().contains(key)) {
                    target.delete(key);
                    deleted++;
                }
            }
        }
        target.pruneEmptyContainers(packPrefix);
        return deleted;
    }

    private static List<Path> walkFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            throw new IOException("Dump root does not exist: " + root);
        }
        try (var stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static String relativize(Path root, Path file) {
        String rel =
                root.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        if (rel.startsWith("meta/") || rel.startsWith("schema/") || rel.equals(VERSIONS) || rel.equals(OBJECTS_INDEX)) {
            return null;
        }
        return rel;
    }

    private static String objectGroup(String rel) {
        int slash = rel.indexOf('/');
        String first = slash < 0 ? rel : rel.substring(0, slash);
        return slash < 0 ? DumpFiles.stripExtension(first) : first;
    }

    private static ArtifactDescriptor.Codec toDtoCodec(DocumentCodec codec) {
        return ArtifactDescriptor.Codec.valueOf(codec.name());
    }

    private static ArtifactDescriptor.Compression toDtoCompression(Compression compression) {
        return ArtifactDescriptor.Compression.valueOf(compression.name());
    }

    private static String emittedPath(String rel, ArtifactDescriptor artifact) {
        if (artifact.codec() == ArtifactDescriptor.Codec.BINARY) {
            return rel;
        }
        return DumpFiles.stripExtension(rel) + "." + artifact.codec().id();
    }

    private static String payloadKey(
            String packPrefix, String snapshotPrefix, String rel, ArtifactDescriptor artifact, boolean dedup) {
        String gzip = artifact.compression() == ArtifactDescriptor.Compression.GZIP ? ".gz" : "";
        if (!dedup) {
            return snapshotPrefix + emittedPath(rel, artifact) + gzip;
        }
        String ext = DumpFiles.extension(emittedPath(rel, artifact));
        return packPrefix + "objects/" + objectGroup(rel) + "/" + artifact.sha256() + (ext.isEmpty() ? "" : "." + ext)
                + gzip;
    }

    private static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 3 + 64);
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(raw);
        }
        return out.toByteArray();
    }

    private static String mediaType(String key, ArtifactDescriptor.Codec codec) {
        return switch (codec) {
            case JSON -> "application/json";
            case NDJSON -> "application/x-ndjson";
            case BINARY -> {
                if (key.endsWith(".webp")) {
                    yield "image/webp";
                }
                if (key.endsWith(".glb")) {
                    yield "model/gltf-binary";
                }
                yield "application/octet-stream";
            }
        };
    }

    private record LiveKeys(Set<String> revisions, Set<String> objects) {}

    private static LiveKeys liveKeys(
            StorageTarget target,
            String packPrefix,
            String segment,
            String currentRevision,
            String currentIndexKey,
            VersionsIndex merged) {
        Set<String> revisions = new TreeSet<>();
        Set<String> objects = new TreeSet<>();
        revisions.add(currentRevision);
        Set<String> currentObjects = objectsInIndex(target, packPrefix, currentIndexKey);
        if (currentObjects == null) {
            return null;
        }
        objects.addAll(currentObjects);
        for (Map.Entry<String, PublishedSnapshot> entry : merged.snapshots().entrySet()) {
            PublishedSnapshot snapshot = entry.getValue();
            if (snapshot == null) {
                return null;
            }
            String revision = revisionOf(packPrefix, entry.getKey(), snapshot.index());
            if (revision == null) {
                return null;
            }
            if (entry.getKey().equals(segment)) {
                revisions.add(revision);
            }
            Set<String> liveObjects = objectsInIndex(target, packPrefix, snapshot.index());
            if (liveObjects == null) {
                return null;
            }
            objects.addAll(liveObjects);
        }
        return new LiveKeys(revisions, objects);
    }

    private static Set<String> objectsInIndex(StorageTarget target, String packPrefix, String indexKey) {
        StoredValue stored;
        try {
            stored = target.readForUpdate(indexKey);
        } catch (IOException e) {
            return null;
        }
        if (stored == null || stored.bytes() == null) {
            return null;
        }
        ObjectsIndex index;
        try {
            index = DumpJson.mapper().readValue(gunzip(stored.bytes()), ObjectsIndex.class);
        } catch (JacksonException | IOException e) {
            return null;
        }
        if (index == null || index.files() == null) {
            return null;
        }
        Set<String> objects = new TreeSet<>();
        for (String key : index.files().values()) {
            if (key != null && key.startsWith(packPrefix + "objects/")) {
                objects.add(key);
            }
        }
        return objects;
    }

    private static String revisionOf(String packPrefix, String version, String indexKey) {
        String prefix = packPrefix + version + "/revisions/";
        if (indexKey == null || !indexKey.startsWith(prefix)) {
            return null;
        }
        String rest = indexKey.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || !rest.substring(slash + 1).equals(OBJECTS_INDEX + ".gz")) {
            return null;
        }
        return rest.substring(0, slash);
    }

    private static byte[] gunzip(byte[] payload) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(payload));
                ByteArrayOutputStream out = new ByteArrayOutputStream(payload.length * 3)) {
            in.transferTo(out);
            return out.toByteArray();
        }
    }

    private static VersionsIndex publishPointer(StorageTarget target, StorageJob job, String revision, String indexKey)
            throws IOException {
        String key = job.packPrefix() + VERSIONS;
        for (int attempt = 0; attempt < CAS_ATTEMPTS; attempt++) {
            StoredValue current = target.readForUpdate(key);
            VersionsIndex merged = mergeVersions(job, readVersions(current, key), revision, indexKey);
            if (target.compareAndPut(
                    key,
                    current == null ? null : current.token(),
                    DumpJson.toCanonicalJsonBytes(merged),
                    "application/json",
                    CACHE_RESOLVER)) {
                return merged;
            }
        }
        throw new IOException("versions.json CAS failed after " + CAS_ATTEMPTS + " attempts: " + key);
    }

    private static VersionsIndex readVersions(StoredValue current, String key) {
        if (current == null || current.bytes() == null || current.bytes().length == 0) {
            return new VersionsIndex(null, null, List.of(), Map.of());
        }
        VersionsIndex parsed;
        try {
            parsed = DumpJson.mapper().readValue(current.bytes(), VersionsIndex.class);
        } catch (JacksonException | IllegalArgumentException e) {
            ExportLog.warn("ignoring malformed versions.json at {}: {}", key, e.getMessage());
            return new VersionsIndex(null, null, List.of(), Map.of());
        }
        if (parsed == null) {
            ExportLog.warn("ignoring malformed versions.json at {}", key);
            return new VersionsIndex(null, null, List.of(), Map.of());
        }
        return normalizeVersions(parsed);
    }

    private static VersionsIndex normalizeVersions(VersionsIndex parsed) {
        Map<String, PublishedSnapshot> snapshots = new TreeMap<>();
        for (Map.Entry<String, PublishedSnapshot> entry : parsed.snapshots().entrySet()) {
            if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                snapshots.put(entry.getKey(), entry.getValue());
            }
        }
        TreeSet<String> versions = new TreeSet<>(VersionOrder::compare);
        for (String version : parsed.versions()) {
            if (snapshots.containsKey(version)) {
                versions.add(version);
            }
        }
        versions.addAll(snapshots.keySet());
        String latest = parsed.latest() != null && versions.contains(parsed.latest()) ? parsed.latest() : null;
        return new VersionsIndex(parsed.pack(), latest, List.copyOf(versions), snapshots);
    }

    private static VersionsIndex mergeVersions(
            StorageJob job, VersionsIndex current, String revision, String indexKey) {
        String segment = job.segment();
        Map<String, PublishedSnapshot> snapshots = new TreeMap<>(current.snapshots());
        if (!"latest".equals(segment)) {
            PublishedSnapshot prior = snapshots.get(segment);
            String publishedAt = prior != null && revision.equals(prior.revision()) && prior.publishedAt() != null
                    ? prior.publishedAt()
                    : Instant.now().toString();
            snapshots.put(segment, new PublishedSnapshot(revision, publishedAt, indexKey));
        }
        TreeSet<String> versions = new TreeSet<>(VersionOrder::compare);
        for (String version : current.versions()) {
            if (snapshots.containsKey(version)) {
                versions.add(version);
            }
        }
        versions.addAll(snapshots.keySet());
        if (!"latest".equals(segment)) {
            versions.add(segment);
        }
        String latest;
        if (job.options().updateLatest() && !versions.isEmpty()) {
            latest = versions.last();
        } else if (current.latest() != null && versions.contains(current.latest())) {
            latest = current.latest();
        } else {
            latest = versions.isEmpty() ? null : versions.last();
        }
        return new VersionsIndex(job.packId(), latest, List.copyOf(versions), snapshots);
    }

    private static void putWithRetry(StorageTarget target, String key, byte[] payload, String contentType)
            throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                target.put(key, payload, contentType, CACHE_OBJECT);
                return;
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(250L << attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw last;
                }
            }
        }
        ExportLog.warn("storage put failed after retries: {}", key);
        throw last;
    }

    private static void joinAll(List<Future<?>> futures) throws IOException {
        List<Throwable> failures = new ArrayList<>();
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (Exception e) {
                failures.add(e);
            }
        }
        if (!failures.isEmpty()) {
            IOException out = new IOException("Storage sync failed for " + failures.size() + " objects");
            failures.forEach(out::addSuppressed);
            throw out;
        }
    }
}
