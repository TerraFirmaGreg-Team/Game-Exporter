package team.terrafirmagreg.exporter.modern.model;

import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.modern.texture.BlockAtlasCache;

@UtilityClass
public class GlbWriter {
    private static final int MAGIC = 0x46546C67;
    private static final int VERSION = 2;
    private static final int JSON = 0x4E4F534A;
    private static final int BIN = 0x004E4942;

    public static final class Mesh extends GlbMesh {}

    public static byte[] encode(Path file, Mesh mesh, Map<String, BlockAtlasCache.Result> atlases) {
        if (mesh.isEmpty()) {
            return null;
        }
        mesh.remapUvs(atlases);

        List<Map<String, Object>> bufferViews = new ArrayList<>();
        List<Map<String, Object>> accessors = new ArrayList<>();
        List<Map<String, Object>> primitives = new ArrayList<>();
        List<byte[]> chunks = new ArrayList<>();
        Map<String, Integer> materials = new LinkedHashMap<>();
        int offset = 0;

        for (GlbMesh.Primitive primitive : mesh.primitives()) {
            byte[] pos = floats(primitive.positions());
            byte[] nrm = floats(primitive.normals());
            byte[] uv = floats(primitive.uvs());
            byte[] col = floats(primitive.colors());
            byte[] idx = ints(primitive.indices());
            int posOff = offset;
            int nrmOff = pad(posOff + pos.length);
            int uvOff = pad(nrmOff + nrm.length);
            int colOff = pad(uvOff + uv.length);
            int idxOff = pad(colOff + col.length);
            offset = pad(idxOff + idx.length);

            int posAccessor = accessors.size();
            bufferViews.add(GlbJson.view(posOff, pos.length, 34962));
            float[][] bounds = GlbJson.bounds3(primitive.positions());
            accessors.add(GlbJson.accessor(
                    bufferViews.size() - 1, primitive.positions().size() / 3, "VEC3", bounds[0], bounds[1]));
            int normalAccessor = accessors.size();
            bufferViews.add(GlbJson.view(nrmOff, nrm.length, 34962));
            accessors.add(GlbJson.accessor(
                    bufferViews.size() - 1, primitive.positions().size() / 3, "VEC3", null, null));
            int uvAccessor = accessors.size();
            bufferViews.add(GlbJson.view(uvOff, uv.length, 34962));
            accessors.add(GlbJson.accessor(
                    bufferViews.size() - 1, primitive.positions().size() / 3, "VEC2", null, null));
            int colorAccessor = accessors.size();
            bufferViews.add(GlbJson.view(colOff, col.length, 34962));
            accessors.add(GlbJson.accessor(
                    bufferViews.size() - 1, primitive.positions().size() / 3, "VEC4", null, null));
            int indexAccessor = accessors.size();
            bufferViews.add(GlbJson.view(idxOff, idx.length, 34963));
            accessors.add(GlbJson.indexAccessor(
                    bufferViews.size() - 1, primitive.indices().size()));
            int material = materials.computeIfAbsent(primitive.page(), ignored -> materials.size());
            primitives.add(
                    GlbJson.primitive(posAccessor, normalAccessor, uvAccessor, colorAccessor, indexAccessor, material));
            chunks.add(pos);
            chunks.add(nrm);
            chunks.add(uv);
            chunks.add(col);
            chunks.add(idx);
        }

        ByteBuffer bin = ByteBuffer.allocate(offset).order(ByteOrder.LITTLE_ENDIAN);
        int chunkOffset = 0;
        for (byte[] chunk : chunks) {
            put(bin, chunkOffset, chunk);
            chunkOffset = pad(chunkOffset + chunk.length);
        }

        Map<String, Object> gltf =
                GlbJson.document(primitives, materials, atlases, file, accessors, bufferViews, offset);

        byte[] json = DumpJson.toCompactJsonBytes(gltf);
        int jsonPad = pad(json.length);
        int total = 12 + 8 + jsonPad + 8 + offset;
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(MAGIC);
        out.putInt(VERSION);
        out.putInt(total);
        out.putInt(jsonPad);
        out.putInt(JSON);
        out.put(json);
        for (int i = json.length; i < jsonPad; i++) {
            out.put((byte) 0x20);
        }
        out.putInt(offset);
        out.putInt(BIN);
        out.put(bin.array());

        return out.array();
    }

    private static int pad(int n) {
        return (n + 3) & ~3;
    }

    private static void put(ByteBuffer buf, int offset, byte[] data) {
        int p = buf.position();
        buf.position(offset);
        buf.put(data);
        buf.position(Math.max(p, offset + data.length));
    }

    private static byte[] floats(FloatList values) {
        ByteBuffer buf = ByteBuffer.allocate(values.size() * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : values) {
            buf.putFloat(v);
        }
        return buf.array();
    }

    private static byte[] ints(IntList values) {
        ByteBuffer buf = ByteBuffer.allocate(values.size() * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int v : values) {
            buf.putInt(v);
        }
        return buf.array();
    }
}
