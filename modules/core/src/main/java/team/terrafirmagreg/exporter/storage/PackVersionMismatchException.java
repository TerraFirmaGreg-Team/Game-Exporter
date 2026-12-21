package team.terrafirmagreg.exporter.storage;

import java.io.IOException;

public final class PackVersionMismatchException extends IOException {
    private static final long serialVersionUID = 1L;

    public PackVersionMismatchException(String message) {
        super(message);
    }
}
