package team.terrafirmagreg.exporter.modern.texture;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitKey;
import team.terrafirmagreg.exporter.modern.mixin.RenderSystemAccessor;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;

public final class BlitCapture {
    private static final long HASH_SEED = 0xcbf29ce484222325L;
    private static final long HASH_PRIME = 0x100000001b3L;
    private static final int POSITION_BYTES = 12;

    private static final ThreadLocal<BlitCapture> SESSION = new ThreadLocal<>();
    private static final Map<VertexFormat, Integer> FORMAT_IDS = new IdentityHashMap<>();
    private static final int[] SHADER_TEXTURES = shaderTextures();
    private static int nextFormatId;

    private static int[] shaderTextures() {
        try {
            return RenderSystemAccessor.gameExporter$shaderTextures();
        } catch (Throwable t) {
            return new int[12];
        }
    }

    private final List<BlitKey> keys = new ArrayList<>();
    private BitSet suppress;
    private int index;
    private int pauseDepth;
    private boolean active;

    private BlitCapture() {}

    public static void begin(BitSet suppress) {
        BlitCapture session = SESSION.get();
        if (session == null) {
            session = new BlitCapture();
            SESSION.set(session);
        }
        session.keys.clear();
        session.index = 0;
        session.pauseDepth = 0;
        session.suppress = suppress;
        session.active = true;
    }

    public static List<BlitKey> end() {
        BlitCapture session = SESSION.get();
        if (session == null || !session.active) {
            return List.of();
        }
        List<BlitKey> out = List.copyOf(session.keys);
        session.keys.clear();
        session.suppress = null;
        session.active = false;
        return out;
    }

    public static boolean active() {
        BlitCapture session = SESSION.get();
        return session != null && session.active;
    }

    public static void pause() {
        BlitCapture session = SESSION.get();
        if (session != null && session.active) {
            session.pauseDepth++;
        }
    }

    public static void resume() {
        BlitCapture session = SESSION.get();
        if (session != null && session.pauseDepth > 0) {
            session.pauseDepth--;
        }
    }

    public static boolean onUpload(
            VertexFormat format, VertexFormat.Mode mode, int vertexCount, ByteBuffer vertexBytes) {
        BlitCapture session = SESSION.get();
        if (session == null || !session.active || session.pauseDepth > 0 || !tracked(format)) {
            return false;
        }
        int size = vertexBytes.remaining();
        byte[] data = new byte[size];
        vertexBytes.get(data);
        int stride = format.getVertexSize();
        long bytes = hash(data, size);
        long frameless = stride > POSITION_BYTES && vertexCount > 0 && (long) stride * vertexCount == size
                ? hashFrameless(data, size, stride, vertexCount)
                : bytes;
        int texture = SHADER_TEXTURES[0];
        BlitKey key = new BlitKey(bytes, frameless, texture, formatId(format), mode.ordinal(), vertexCount);
        int position = session.index++;
        session.keys.add(key);
        return session.suppress != null && session.suppress.get(position);
    }

    public static boolean onUpload(BufferBuilder.RenderedBuffer buffer) {
        BufferBuilder.DrawState state = buffer.drawState();
        VertexFormat format = state.format();
        BlitCapture session = SESSION.get();
        if (session == null || !session.active || session.pauseDepth > 0 || !tracked(format)) {
            return false;
        }
        return onUpload(format, state.mode(), state.vertexCount(), buffer.vertexBuffer());
    }

    public static boolean suppressSlotFluid(VertexFormat format) {
        if (!SceneCapture.suppressed() || !tracked(format)) {
            return false;
        }
        int atlas = blocksAtlasId();
        return atlas > 0 && SHADER_TEXTURES[0] == atlas;
    }

    private static volatile int blocksAtlasId = -1;

    private static int blocksAtlasId() {
        int id = blocksAtlasId;
        if (id < 0) {
            try {
                id = Minecraft.getInstance()
                        .getTextureManager()
                        .getTexture(TextureAtlas.LOCATION_BLOCKS)
                        .getId();
            } catch (Throwable t) {
                return -1;
            }
            blocksAtlasId = id;
        }
        return id;
    }

    private static boolean tracked(VertexFormat format) {
        boolean position = false;
        for (VertexFormatElement element : format.getElements()) {
            switch (element.getUsage()) {
                case POSITION -> position = true;
                case COLOR -> {}
                case UV -> {
                    if (element.getIndex() != 0) {
                        return false;
                    }
                }
                default -> {
                    return false;
                }
            }
        }
        return position;
    }

    private static int formatId(VertexFormat format) {
        Integer id = FORMAT_IDS.get(format);
        if (id == null) {
            id = nextFormatId++;
            FORMAT_IDS.put(format, id);
        }
        return id;
    }

    private static long hash(byte[] data, int length) {
        long h = HASH_SEED;
        for (int i = 0; i < length; i++) {
            h ^= data[i] & 0xff;
            h *= HASH_PRIME;
        }
        return h;
    }

    private static long hashFrameless(byte[] data, int size, int stride, int vertexCount) {
        long h = HASH_SEED;
        for (int v = 0; v < vertexCount; v++) {
            int start = v * stride + POSITION_BYTES;
            int end = Math.min((v + 1) * stride, size);
            for (int i = start; i < end; i++) {
                h ^= data[i] & 0xff;
                h *= HASH_PRIME;
            }
        }
        return h;
    }
}
