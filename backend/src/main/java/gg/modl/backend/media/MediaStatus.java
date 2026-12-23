package gg.modl.backend.media;

import java.util.Arrays;
import java.util.Optional;

public enum MediaStatus {
    PENDING("PENDING"),
    COMPLETE("COMPLETE"),
    FAILED("FAILED");

    private final String id;

    MediaStatus(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean attachable() {
        return this != FAILED;
    }

    public static Optional<MediaStatus> fromId(String id) {
        return Arrays.stream(values()).filter(status -> status.id.equals(id)).findFirst();
    }
}
