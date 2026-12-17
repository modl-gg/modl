package gg.modl.update;

import java.nio.file.Path;

public final class UnrecoverableUpdate {
    private UnrecoverableUpdate() {
    }

    public static String refusal(UpdateTransaction pending, Path pendingFile) {
        if (pending.rollbackAllowed()) {
            throw new IllegalArgumentException("The update " + pending.id() + " can still return to modl " + pending.from());
        }
        return "The update from modl " + pending.from() + " to " + pending.to() + " did not finish and may have changed the database,"
            + " and no pre-update backup exists, so modl cannot return to " + pending.from() + " by itself. Start modl " + pending.to()
            + " to finish the update, or restore your own database backup, move " + pendingFile + " away, and start modl "
            + pending.from() + ".";
    }
}
