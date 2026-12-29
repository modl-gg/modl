package gg.modl.update.state;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

public final class UpdateStateException extends IOException {
    private static final long serialVersionUID = 1L;

    private static final String START_REMEDY = ". Move it away or restore it to start modl.";

    private final transient Path file;

    private UpdateStateException(Path file, String message, @Nullable Throwable cause) {
        super(message, cause);
        this.file = file;
    }

    static UpdateStateException stoppingTheStart(Path file, String problem, @Nullable Throwable cause) {
        return new UpdateStateException(file, file + " " + problem + START_REMEDY, cause);
    }

    static UpdateStateException besideTheStart(Path file, String problem, @Nullable Throwable cause) {
        return new UpdateStateException(file, file + " " + problem, cause);
    }

    public Path file() {
        return file;
    }
}
