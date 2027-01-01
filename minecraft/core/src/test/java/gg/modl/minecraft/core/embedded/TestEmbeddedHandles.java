package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.EmbeddedHostContract.Outputs;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class TestEmbeddedHandles {
    private TestEmbeddedHandles() {
    }

    public static EmbeddedServerHandle running(Path folder, BackendEndpoint endpoint, PluginLogger logger, Runnable onClose)
            throws Exception {
        return running(folder, endpoint, logger, onClose, TimeUnit.SECONDS.toMillis(EmbeddedServerHandle.ABANDON_AFTER_SECONDS));
    }

    static EmbeddedServerHandle running(Path folder, BackendEndpoint endpoint, PluginLogger logger, Runnable onClose,
                                        long abandonAfterMillis) throws Exception {
        return reporting(folder, endpoint, new Outputs(endpoint.baseUrl(), null, endpoint.baseUrl(), EmbeddedReleases.PLUGIN.toString(),
                false), logger, onClose, abandonAfterMillis);
    }

    public static EmbeddedServerHandle starting(Path folder, BackendEndpoint endpoint, PluginLogger logger, Consumer<ClassLoader> onStart)
            throws Exception {
        EmbeddedServerLock lock = EmbeddedServerLock.acquire(folder.resolve("server.lock"), () -> false);
        Outputs outputs = new Outputs(endpoint.baseUrl(), null, endpoint.baseUrl(), EmbeddedReleases.PLUGIN.toString(), false);
        return EmbeddedServerHandle.start(Collections.<Path>emptyList(), lock, endpoint, logger, loader -> {
            onStart.accept(loader);
            return new Server(outputs, () -> { });
        });
    }

    static EmbeddedServerHandle reporting(Path folder, BackendEndpoint endpoint, Outputs outputs, PluginLogger logger, Runnable onClose,
                                          long abandonAfterMillis) throws Exception {
        EmbeddedServerLock lock = EmbeddedServerLock.acquire(folder.resolve("server.lock"), () -> false);
        return EmbeddedServerHandle.start(Collections.<Path>emptyList(), lock, endpoint, logger, loader -> new Server(outputs, onClose),
                abandonAfterMillis);
    }

    private static final class Server implements AutoCloseable, Supplier<Map<String, String>> {
        private final Outputs outputs;
        private final Runnable onClose;

        private Server(Outputs outputs, Runnable onClose) {
            this.outputs = outputs;
            this.onClose = onClose;
        }

        @Override
        public Map<String, String> get() {
            return outputs.toMap();
        }

        @Override
        public void close() {
            onClose.run();
        }
    }
}
