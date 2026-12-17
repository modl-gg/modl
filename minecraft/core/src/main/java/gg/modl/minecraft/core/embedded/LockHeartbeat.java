package gg.modl.minecraft.core.embedded;

import org.jspecify.annotations.Nullable;

final class LockHeartbeat implements Runnable {
    private volatile @Nullable EmbeddedServerLock followed;

    void follow(EmbeddedServerLock lock) {
        followed = lock;
    }

    void stop() {
        followed = null;
    }

    @Override
    public void run() {
        EmbeddedServerLock lock = followed;
        if (lock != null) lock.progress();
    }
}
