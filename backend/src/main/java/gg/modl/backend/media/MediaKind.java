package gg.modl.backend.media;

import java.util.Arrays;
import java.util.Optional;

public enum MediaKind {
    REPLAY("REPLAY"),
    VOICE("VOICE");

    private final String id;

    MediaKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<MediaKind> fromId(String id) {
        return Arrays.stream(values()).filter(kind -> kind.id.equals(id)).findFirst();
    }
}
