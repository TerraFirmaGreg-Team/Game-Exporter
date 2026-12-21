package team.terrafirmagreg.exporter.modern.recipe;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

final class GridFlood {

    record Region(int minX, int minY, int maxX, int maxY) {
        int w() {
            return maxX - minX + 1;
        }

        int h() {
            return maxY - minY + 1;
        }
    }

    private GridFlood() {}

    static Region flood(boolean[] present, boolean[] seen, int start, int gw, int gh, IntFunction<Object> keyOf) {
        Object sig = keyOf.apply(start);
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        List<Integer> stack = new ArrayList<>();
        stack.add(start);
        seen[start] = true;
        while (!stack.isEmpty()) {
            int c = stack.removeLast();
            int cx = c % gw;
            int cy = c / gw;
            minX = Math.min(minX, cx);
            minY = Math.min(minY, cy);
            maxX = Math.max(maxX, cx);
            maxY = Math.max(maxY, cy);
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = cx + dx;
                    int ny = cy + dy;
                    if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) {
                        continue;
                    }
                    int n = ny * gw + nx;
                    if (present[n] && !seen[n] && keyOf.apply(n).equals(sig)) {
                        seen[n] = true;
                        stack.add(n);
                    }
                }
            }
        }
        return new Region(minX, minY, maxX, maxY);
    }
}
