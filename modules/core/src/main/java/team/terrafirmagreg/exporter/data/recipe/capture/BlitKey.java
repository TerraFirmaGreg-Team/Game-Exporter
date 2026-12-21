package team.terrafirmagreg.exporter.data.recipe.capture;

public record BlitKey(long bytes, long frameless, int texture, int format, int mode, int vertices) {

    public boolean matchesContent(BlitKey other) {
        return other != null
                && bytes == other.bytes
                && texture == other.texture
                && format == other.format
                && mode == other.mode
                && vertices == other.vertices;
    }

    public boolean matchesStructure(BlitKey other) {
        return other != null
                && frameless == other.frameless
                && texture == other.texture
                && format == other.format
                && mode == other.mode
                && vertices == other.vertices;
    }
}
