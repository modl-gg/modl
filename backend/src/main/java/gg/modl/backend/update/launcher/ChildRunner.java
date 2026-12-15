package gg.modl.backend.update.launcher;

import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;

interface ChildRunner {
    ChildExit run(List<String> command, @Nullable AttemptDeadline deadline) throws IOException, InterruptedException;

    boolean stopping();
}
