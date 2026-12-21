package team.terrafirmagreg.exporter.modern.model;

import it.unimi.dsi.fastutil.floats.FloatList;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.modern.texture.BlockAtlasCache;

@UtilityClass
final class GlbJson {
    static Map<String, Object> document(
            List<Map<String, Object>> primitives,
            Map<String, Integer> materials,
            Map<String, BlockAtlasCache.Result> atlases,
            Path file,
            List<Map<String, Object>> accessors,
            List<Map<String, Object>> bufferViews,
            int offset) {
        Map<String, Object> gltf = new LinkedHashMap<>();
        Map<String, Object> asset = new LinkedHashMap<>();
        asset.put("version", "2.0");
        asset.put("generator", "game-exporter");
        gltf.put("asset", asset);
        gltf.put("scene", 0);
        gltf.put("scenes", List.of(Map.of("nodes", List.of(0))));
        gltf.put("nodes", List.of(Map.of("mesh", 0)));
        gltf.put("meshes", List.of(Map.of("primitives", primitives)));
        gltf.put("materials", materialRecords(materials));
        gltf.put("textures", textureRecords(materials));
        Map<String, Object> sampler = new LinkedHashMap<>();
        sampler.put("magFilter", 9728);
        sampler.put("minFilter", 9984);
        sampler.put("wrapS", 10497);
        sampler.put("wrapT", 10497);
        gltf.put("samplers", List.of(sampler));
        gltf.put("images", imageRecords(materials, atlases, file));
        gltf.put("accessors", accessors);
        gltf.put("bufferViews", bufferViews);
        gltf.put("buffers", List.of(Map.of("byteLength", offset)));
        return gltf;
    }

    static Map<String, Object> primitive(
            int posAccessor, int normalAccessor, int uvAccessor, int colorAccessor, int indexAccessor, int material) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("POSITION", posAccessor);
        attributes.put("NORMAL", normalAccessor);
        attributes.put("TEXCOORD_0", uvAccessor);
        attributes.put("COLOR_0", colorAccessor);
        Map<String, Object> primitive = new LinkedHashMap<>();
        primitive.put("attributes", attributes);
        primitive.put("indices", indexAccessor);
        primitive.put("material", material);
        return primitive;
    }

    static Map<String, Object> indexAccessor(int view, int count) {
        Map<String, Object> accessor = new LinkedHashMap<>();
        accessor.put("bufferView", view);
        accessor.put("componentType", 5125);
        accessor.put("count", count);
        accessor.put("type", "SCALAR");
        return accessor;
    }

    static List<Map<String, Object>> materialRecords(Map<String, Integer> materials) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int index = 0; index < materials.size(); index++) {
            Map<String, Object> baseColorTexture = new LinkedHashMap<>();
            baseColorTexture.put("index", index);
            Map<String, Object> pbr = new LinkedHashMap<>();
            pbr.put("baseColorTexture", baseColorTexture);
            pbr.put("metallicFactor", 0);
            pbr.put("roughnessFactor", 1);
            Map<String, Object> material = new LinkedHashMap<>();
            material.put("pbrMetallicRoughness", pbr);
            material.put("alphaMode", "MASK");
            material.put("alphaCutoff", 0.5);
            material.put("doubleSided", true);
            out.add(material);
        }
        return out;
    }

    static List<Map<String, Object>> textureRecords(Map<String, Integer> materials) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int index = 0; index < materials.size(); index++) {
            Map<String, Object> texture = new LinkedHashMap<>();
            texture.put("sampler", 0);
            texture.put("source", index);
            out.add(texture);
        }
        return out;
    }

    static List<Map<String, Object>> imageRecords(
            Map<String, Integer> materials, Map<String, BlockAtlasCache.Result> atlases, Path glbFile) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String page : materials.keySet()) {
            Path png = GlbMesh.atlas(atlases, page).png();
            out.add(Map.of("uri", relativeUri(glbFile, png)));
        }
        return out;
    }

    private static String relativeUri(Path fromFile, Path toFile) {
        Path from = fromFile.getParent().toAbsolutePath().normalize();
        Path to = toFile.toAbsolutePath().normalize();
        return from.relativize(to).toString().replace('\\', '/');
    }

    static Map<String, Object> accessor(int view, int count, String type, float[] min, float[] max) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bufferView", view);
        m.put("componentType", 5126);
        m.put("count", count);
        m.put("type", type);
        if (min != null) {
            m.put("min", min);
        }
        if (max != null) {
            m.put("max", max);
        }
        return m;
    }

    static Map<String, Object> view(int offset, int length, int target) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("buffer", 0);
        m.put("byteOffset", offset);
        m.put("byteLength", length);
        if (target != 0) {
            m.put("target", target);
        }
        return m;
    }

    static float[][] bounds3(FloatList p) {
        float[] mn = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] mx = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (int i = 0; i + 2 < p.size(); i += 3) {
            for (int k = 0; k < 3; k++) {
                mn[k] = Math.min(mn[k], p.getFloat(i + k));
                mx[k] = Math.max(mx[k], p.getFloat(i + k));
            }
        }
        return new float[][] {mn, mx};
    }
}
