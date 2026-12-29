package gg.modl.update.state;

import java.nio.file.Path;
import java.util.Optional;

public final class UnrecoverableUpdate {
    private UnrecoverableUpdate() {
    }

    public static Optional<String> refusalFor(UpdateTransaction pending, Path pendingFile) {
        if (pending.rollbackAllowed()) {
            return Optional.empty();
        }
        return Optional.of("The update from modl " + pending.from() + " to " + pending.to() + " did not finish and may have changed"
            + " the database, and no pre-update backup exists, so modl cannot return to " + pending.from() + " by itself. Replace this"
            + " modl with modl " + pending.to() + " (the server jar, the plugin, or the image tag) to finish the update, or restore your"
            + " own database backup, move " + pendingFile + " away, and start modl " + pending.from() + ".");
    }
}
