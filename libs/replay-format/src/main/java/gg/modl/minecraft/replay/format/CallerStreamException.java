package gg.modl.minecraft.replay.format;

import java.io.IOException;

final class CallerStreamException extends IOException {
    private final IOException failure;

    CallerStreamException(IOException failure) {
        super(failure.getMessage(), failure);
        this.failure = failure;
    }

    IOException failure() {
        return failure;
    }
}
