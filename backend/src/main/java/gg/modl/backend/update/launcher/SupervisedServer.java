package gg.modl.backend.update.launcher;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;

final class SupervisedServer implements ChildRunner {
    static final Duration STOP_GRACE = Duration.ofSeconds(30);
    private static final long POLL_MILLIS = 1000;

    private final String launcherDescriptor;
    private final PrintStream out;
    private volatile @Nullable Process child;
    private volatile boolean stopping;

    SupervisedServer(String launcherDescriptor, PrintStream out) {
        this.launcherDescriptor = launcherDescriptor;
        this.out = out;
        Runtime.getRuntime().addShutdownHook(new Thread(this::stopChild, "modl-launcher-stop"));
    }

    @Override
    public boolean stopping() {
        return stopping;
    }

    @Override
    public ChildExit run(List<String> command, @Nullable AttemptDeadline deadline) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command)
            .directory(Path.of("").toAbsolutePath().toFile())
            .redirectOutput(ProcessBuilder.Redirect.INHERIT)
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .redirectInput(ProcessBuilder.Redirect.PIPE);
        ServerProcessCommand.prepareEnvironment(builder.environment(), launcherDescriptor);
        Process process = builder.start();
        child = process;
        while (!process.waitFor(POLL_MILLIS, TimeUnit.MILLISECONDS)) {
            if (deadline != null && deadline.armed() && deadline.check() == AttemptDeadline.Verdict.STOP) {
                out.println("modl made no progress while starting the update; stopping it");
                stop(process);
                return new ChildExit(process.exitValue(), true);
            }
        }
        return new ChildExit(process.exitValue(), false);
    }

    private void stopChild() {
        stopping = true;
        Process process = child;
        if (process != null && process.isAlive()) {
            stop(process);
        }
    }

    static void stop(Process process) {
        try {
            OutputStream pipe = process.getOutputStream();
            pipe.close();
        } catch (IOException ignored) {
            process.destroy();
        }
        try {
            if (!process.waitFor(STOP_GRACE.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
