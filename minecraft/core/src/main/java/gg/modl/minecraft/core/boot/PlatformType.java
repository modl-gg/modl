package gg.modl.minecraft.core.boot;

public enum PlatformType {
    SPIGOT,
    BUNGEECORD,
    VELOCITY,
    FABRIC;

    public boolean isProxy() {
        return this == BUNGEECORD || this == VELOCITY;
    }

    public boolean shadesRuntimeLibraries() {
        return this == FABRIC;
    }
}
