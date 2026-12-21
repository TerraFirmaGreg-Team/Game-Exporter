package team.terrafirmagreg.exporter.modern.recipe;

import team.terrafirmagreg.exporter.util.ExportLog;

final class CardStats {
    int renders;
    int waits;
    int animated;
    int batched;
    int deferred;
    int reshoots;
    int capped;
    int individual;
    int verifyMismatch;
    long renderMs;
    long readbackMs;

    String summary() {
        StringBuilder sb = new StringBuilder();
        count(sb, "batched", batched);
        count(sb, "deferred", deferred);
        count(sb, "capped", capped);
        count(sb, "individual", individual);
        count(sb, "waits", waits);
        count(sb, "animated", animated);
        count(sb, "reshoots", reshoots);
        count(sb, "verifyMismatch", verifyMismatch);
        count(sb, "renders", renders);
        if (renderMs >= 100) {
            sb.append("render=").append(ExportLog.humanMs(renderMs)).append(' ');
        }
        if (readbackMs >= 100) {
            sb.append("readback=").append(ExportLog.humanMs(readbackMs)).append(' ');
        }
        return sb.toString().trim();
    }

    private static void count(StringBuilder sb, String key, long value) {
        if (value != 0) {
            sb.append(key).append('=').append(value).append(' ');
        }
    }
}
