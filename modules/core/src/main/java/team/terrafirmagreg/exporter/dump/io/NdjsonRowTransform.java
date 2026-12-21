package team.terrafirmagreg.exporter.dump.io;

import tools.jackson.databind.node.ObjectNode;

@FunctionalInterface
public interface NdjsonRowTransform<T> {
    ObjectNode apply(String key, T row);
}
