package gg.modl.minecraft.core.connection;

public enum ProxyForwarding {
    NONE,
    BUNGEECORD,
    VELOCITY,
    FABRIC_PROXY_LITE,
    PROXY_COMPATIBLE_FORGE,
    NEOVELOCITY;

    public boolean isEnabled() {
        return this != NONE;
    }

    public boolean forwardsIdentitiesVerifiedByASharedSecret() {
        return this == VELOCITY || this == FABRIC_PROXY_LITE || this == PROXY_COMPATIBLE_FORGE || this == NEOVELOCITY;
    }
}
