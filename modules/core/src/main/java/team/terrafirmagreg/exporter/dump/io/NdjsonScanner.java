package team.terrafirmagreg.exporter.dump.io;

import java.util.List;
import java.util.Map;

@FunctionalInterface
public interface NdjsonScanner<T> {
    NdjsonScan<T> scan(List<Map.Entry<String, T>> rows);
}
