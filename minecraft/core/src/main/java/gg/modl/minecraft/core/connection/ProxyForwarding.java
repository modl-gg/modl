package gg.modl.minecraft.core.connection;

public enum ProxyForwarding {
    NONE,
    BUNGEECORD,
    VELOCITY,
    FABRIC_PROXY_LITE;

    public boolean isEnabled() {
        return this != NONE;
    }

    public boolean forwardsIdentitiesVerifiedByASharedSecret() {
        return this == VELOCITY || this == FABRIC_PROXY_LITE;
    }
}
