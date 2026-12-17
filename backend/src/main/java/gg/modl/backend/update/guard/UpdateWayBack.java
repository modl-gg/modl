package gg.modl.backend.update.guard;

import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.guard.UpgradeDecision.Action;
import gg.modl.backend.update.guard.UpgradeDecision.Refuse;
import gg.modl.backend.update.guard.UpgradeDecision.RollBack;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.UpdateTransaction;
import java.nio.file.Path;

public final class UpdateWayBack {
    private UpdateWayBack() {
    }

    public static String describe(UpdateTransaction pending, DeploymentProfile profile, Path pendingFile) {
        Action action = UpgradeDecision.returnTo(pending, pendingFile);
        if (action instanceof Refuse refuse) {
            return refuse.message();
        }
        boolean restores = action instanceof RollBack rollBack && rollBack.restore();
        ReleaseVersion previous = pending.from();
        if (pending.kind().supervised() && profile.supervisesStarts()) {
            return restores
                ? "modl returns to " + previous + " on its own and restores the database from the pre-update backup."
                : "modl returns to " + previous + " on its own; the database was not changed.";
        }
        return restores
            ? profile.startInstruction(previous) + "; modl " + previous + " restores the database from the pre-update backup by itself."
            : profile.startInstruction(previous) + "; the database was not changed.";
    }
}
