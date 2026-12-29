package gg.modl.backend.update.rollout;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.update.install.InstallCommand;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.update.release.SignedRelease;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class ScriptedInstaller implements UpdateInstaller {
    final List<String> installed = new ArrayList<>();
    final List<CompletableFuture<Void>> preparations = new ArrayList<>();
    boolean conflicts;
    private InstallState state = InstallState.IDLE;

    @Override
    public InstallState state() {
        return state;
    }

    @Override
    public void install(InstallCommand command) {
        if (conflicts) {
            throw new ConflictException("An import is running", MaintenanceConflicts.UPDATE_IMPORT_RUNNING);
        }
        String version = command.release().version().toString();
        installed.add(version + " for " + command.requestedBy());
        state = new InstallState(InstallStage.DOWNLOADING, version, null, 0);
    }

    @Override
    public CompletableFuture<Void> prepare(SignedRelease release) {
        CompletableFuture<Void> preparation = new CompletableFuture<>();
        preparations.add(preparation);
        return preparation;
    }

    void downloaded() {
        preparations.getLast().complete(null);
    }

    void downloadFailed() {
        preparations.getLast().completeExceptionally(new IllegalStateException("offline"));
    }

    void failed(InstallProblem problem) {
        state = new InstallState(InstallStage.FAILED, state.targetVersion(), problem, 0);
    }
}
