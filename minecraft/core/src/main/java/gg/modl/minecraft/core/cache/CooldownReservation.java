package gg.modl.minecraft.core.cache;

public final class CooldownReservation {
    private final Runnable release;

    CooldownReservation(Runnable release) {
        this.release = release;
    }

    public void release() {
        release.run();
    }
}
