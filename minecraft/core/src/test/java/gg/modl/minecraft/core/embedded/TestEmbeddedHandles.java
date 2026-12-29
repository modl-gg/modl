package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.EmbeddedHostContract.Outputs;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.function.Supplier;

public final class TestEmbeddedHandles {
    private TestEmbeddedHandles() {
    }

    public static EmbeddedServerHandle running(Path folder, BackendEndpoint endpoint, PluginLogger logger, Runnable onClose)
            throws Exception {
        EmbeddedServerLock lock = EmbeddedServerLock.acquire(folder.resolve("server.lock"), () -> false);
        Outputs outputs = new Outputs(endpoint.baseUrl(), endpoint.baseUrl(), EmbeddedReleases.PLUGIN.toString());
        return EmbeddedServerHandle.start(Collections.<Path>emptyList(), lock, endpoint, logger, loader -> new Server(outputs, onClose));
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
