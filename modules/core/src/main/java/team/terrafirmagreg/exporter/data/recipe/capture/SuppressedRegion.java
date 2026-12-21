package team.terrafirmagreg.exporter.data.recipe.capture;

public record SuppressedRegion(int x, int y, int w, int h) {

    public boolean overlaps(int rx, int ry, int rw, int rh) {
        return x < rx + rw && rx < x + w && y < ry + rh && ry < y + h;
    }
}
