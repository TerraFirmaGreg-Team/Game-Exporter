package team.terrafirmagreg.exporter.modern.model;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import team.terrafirmagreg.exporter.modern.texture.BlockAtlasCache;

public class GlbMesh {
    private final Map<String, Primitive> primitives = new LinkedHashMap<>();

    public void addQuad(
            BlockAtlasCache.Sprite sprite,
            float[] px,
            float[] py,
            float[] pz,
            float nx,
            float ny,
            float nz,
            float[] u,
            float[] v,
            float[] rgba) {
        Primitive primitive = primitives.computeIfAbsent(sprite.page(), ignored -> new Primitive(sprite.page()));
        if (!primitive.faces.add(QuadKey.of(sprite, px, py, pz, u, v, rgba))) {
            return;
        }
        int base = primitive.positions.size() / 3;
        int uvOffset = primitive.uvs.size();
        for (int i = 0; i < 4; i++) {
            primitive.positions.add(px[i]);
            primitive.positions.add(py[i]);
            primitive.positions.add(pz[i]);
            primitive.normals.add(nx);
            primitive.normals.add(ny);
            primitive.normals.add(nz);
            primitive.uvs.add(u[i]);
            primitive.uvs.add(v[i]);
            primitive.colors.add(rgba[i * 4]);
            primitive.colors.add(rgba[i * 4 + 1]);
            primitive.colors.add(rgba[i * 4 + 2]);
            primitive.colors.add(rgba[i * 4 + 3]);
        }
        primitive.indices.add(base);
        primitive.indices.add(base + 1);
        primitive.indices.add(base + 2);
        primitive.indices.add(base);
        primitive.indices.add(base + 2);
        primitive.indices.add(base + 3);
        primitive.quads.add(new Quad(sprite, uvOffset));
    }

    public boolean isEmpty() {
        return primitives.isEmpty();
    }

    public int contentHash() {
        int hash = 1;
        for (Map.Entry<String, Primitive> entry : primitives.entrySet()) {
            Primitive primitive = entry.getValue();
            hash = 31 * hash + entry.getKey().hashCode();
            hash = 31 * hash + primitive.positions.hashCode();
            hash = 31 * hash + primitive.normals.hashCode();
            hash = 31 * hash + primitive.uvs.hashCode();
            hash = 31 * hash + primitive.colors.hashCode();
            hash = 31 * hash + primitive.indices.hashCode();
            for (Quad quad : primitive.quads) {
                hash = 31 * hash + quad.sprite().id().hashCode();
            }
        }
        return hash;
    }

    Set<BlockAtlasCache.Sprite> sprites() {
        Set<BlockAtlasCache.Sprite> sprites = new LinkedHashSet<>();
        for (Primitive primitive : primitives.values()) {
            for (Quad quad : primitive.quads) {
                sprites.add(quad.sprite());
            }
        }
        return sprites;
    }

    boolean layoutChanged(Map<String, BlockAtlasCache.Result> atlases) {
        return primitives.keySet().stream()
                .anyMatch(page -> atlas(atlases, page).layoutChanged());
    }

    void remapUvs(Map<String, BlockAtlasCache.Result> atlases) {
        for (Primitive primitive : primitives.values()) {
            BlockAtlasCache.Result atlas = atlas(atlases, primitive.page);
            for (Quad quad : primitive.quads) {
                for (int vertex = 0; vertex < 4; vertex++) {
                    int index = quad.uvOffset() + vertex * 2;
                    primitive.uvs.set(index, atlas.remapU(quad.sprite(), primitive.uvs.getFloat(index)));
                    primitive.uvs.set(index + 1, atlas.remapV(quad.sprite(), primitive.uvs.getFloat(index + 1)));
                }
            }
        }
    }

    static BlockAtlasCache.Result atlas(Map<String, BlockAtlasCache.Result> atlases, String page) {
        BlockAtlasCache.Result atlas = atlases.get(page);
        if (atlas == null) {
            throw new IllegalArgumentException("Missing texture page for " + page);
        }
        return atlas;
    }

    Iterable<Primitive> primitives() {
        return primitives.values();
    }

    static final class Primitive {
        private final String page;
        private final FloatList positions = new FloatArrayList();
        private final FloatList normals = new FloatArrayList();
        private final FloatList uvs = new FloatArrayList();
        private final FloatList colors = new FloatArrayList();
        private final IntList indices = new IntArrayList();
        private final List<Quad> quads = new ArrayList<>();
        private final Set<QuadKey> faces = new LinkedHashSet<>();

        private Primitive(String page) {
            this.page = page;
        }

        String page() {
            return page;
        }

        FloatList positions() {
            return positions;
        }

        FloatList normals() {
            return normals;
        }

        FloatList uvs() {
            return uvs;
        }

        FloatList colors() {
            return colors;
        }

        IntList indices() {
            return indices;
        }
    }

    private record Quad(BlockAtlasCache.Sprite sprite, int uvOffset) {}

    private record Position(int x, int y, int z) {}

    private record Uv(int u, int v) {}

    private record Color(int r, int g, int b, int a) {}

    private record QuadKey(BlockAtlasCache.Sprite sprite, List<Position> positions, List<Uv> uvs, List<Color> colors) {
        private static final Comparator<Position> POSITION_ORDER = Comparator.comparingInt(Position::x)
                .thenComparingInt(Position::y)
                .thenComparingInt(Position::z);
        private static final Comparator<Uv> UV_ORDER =
                Comparator.comparingInt(Uv::u).thenComparingInt(Uv::v);

        static QuadKey of(
                BlockAtlasCache.Sprite sprite, float[] px, float[] py, float[] pz, float[] u, float[] v, float[] rgba) {
            List<Position> positions = new ArrayList<>(4);
            List<Uv> uvs = new ArrayList<>(4);
            List<Color> colors = new ArrayList<>(4);
            for (int index = 0; index < 4; index++) {
                positions.add(new Position(
                        Float.floatToIntBits(px[index]),
                        Float.floatToIntBits(py[index]),
                        Float.floatToIntBits(pz[index])));
                uvs.add(new Uv(Float.floatToIntBits(u[index]), Float.floatToIntBits(v[index])));
                colors.add(new Color(
                        Float.floatToIntBits(rgba[index * 4]),
                        Float.floatToIntBits(rgba[index * 4 + 1]),
                        Float.floatToIntBits(rgba[index * 4 + 2]),
                        Float.floatToIntBits(rgba[index * 4 + 3])));
            }
            positions.sort(POSITION_ORDER);
            uvs.sort(UV_ORDER);
            return new QuadKey(sprite, List.copyOf(positions), List.copyOf(uvs), List.copyOf(colors));
        }
    }
}
