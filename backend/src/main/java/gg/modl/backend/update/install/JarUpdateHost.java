package gg.modl.backend.update.install;

import gg.modl.update.release.SignedRelease;

final class JarUpdateHost implements UpdateHost {
    private final Runnable restart;

    JarUpdateHost(Runnable restart) {
        this.restart = restart;
    }

    @Override
    public void prepare(SignedRelease release) {
    }

    @Override
    public void restart() {
        restart.run();
    }
}
