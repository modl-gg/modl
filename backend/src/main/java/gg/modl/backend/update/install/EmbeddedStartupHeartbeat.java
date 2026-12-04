package gg.modl.backend.update.install;

import gg.modl.backend.database.selection.StartupHeartbeat;
import gg.modl.update.EmbeddedUpdateContract;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

public final class EmbeddedStartupHeartbeat {
    private EmbeddedStartupHeartbeat() {
    }

    public static StartupHeartbeat of(@Nullable EmbeddedUpdateInputs embedded) {
        if (embedded == null) {
            return StartupHeartbeat.NONE;
        }
        Consumer<String> phase = embedded.phase();
        return () -> phase.accept(EmbeddedUpdateContract.PHASE_STARTUP_HEARTBEAT);
    }
}
