package gg.modl.minecraft.core.boot;

public enum PlatformType {
    SPIGOT,
    BUNGEECORD,
    VELOCITY,
    FABRIC,
    NEOFORGE,
    FORGE;

    public boolean isProxy() {
        return this == BUNGEECORD || this == VELOCITY;
    }
}
