package gg.modl.backend.update.install;

import gg.modl.update.release.SignedRelease;
import java.io.IOException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

final class EmbeddedHostBridge implements UpdateHost {
    static final long PREPARE_LIMIT_MINUTES = 30;

    private final Function<String, CompletionStage<Void>> prepare;
    private final Runnable restart;

    EmbeddedHostBridge(Function<String, CompletionStage<Void>> prepare, Runnable restart) {
        this.prepare = prepare;
        this.restart = restart;
    }

    @Override
    public void prepare(SignedRelease release) throws IOException {
        try {
            prepare.apply(release.version().toString()).toCompletableFuture().get(PREPARE_LIMIT_MINUTES, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            Throwable failure = cause != null ? cause : e;
            throw new IOException("The plugin could not prepare modl " + release.version() + ": " + failure.getMessage(), e);
        } catch (TimeoutException e) {
            throw new IOException("The plugin did not prepare modl " + release.version() + " within " + PREPARE_LIMIT_MINUTES
                + " minutes", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while the plugin prepared modl " + release.version(), e);
        }
    }

    @Override
    public void restart() {
        restart.run();
    }
}
