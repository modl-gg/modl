package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateProblem;

import java.nio.file.Path;

final class StopSwap implements JarSwap {
    private final RunningJar running;
    private final boolean windows;

    StopSwap(RunningJar running, boolean windows) {
        this.running = running;
        this.windows = windows;
    }

    @Override
    public boolean appliedByTheServer() {
        return false;
    }

    @Override
    public void requirePossible() throws SelfUpdateException {
        if (windows) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_LOCKED, "Windows keeps " + running.name() + " locked while the"
                    + " server runs, so replace it by hand");
        }
        running.requireReplaceable();
    }

    @Override
    public void place(Path source, String sha256) throws SelfUpdateException {
        JarCopy.intoPlace(source, sha256, running, running.file());
    }

    @Override
    public void withdraw(String sha256) {
    }

    @Override
    public void removeLeftovers() {
        JarCopy.discard(running.directory().resolve(JarCopy.PARTIAL_NAME));
    }
}
