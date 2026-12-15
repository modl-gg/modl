package gg.modl.minecraft.core.connection;

public enum ProxyForwarding {
    NONE(""),
    BUNGEECORD("Paper proxies.bungee-cord.enabled or spigot.yml settings.bungeecord"),
    VELOCITY("Paper proxies.velocity.enabled"),
    FABRIC_PROXY_LITE("FabricProxy-Lite");

    private final String source;

    ProxyForwarding(String source) {
        this.source = source;
    }

    public boolean isEnabled() {
        return this != NONE;
    }

    public boolean forwardsIdentitiesVerifiedByASharedSecret() {
        return this == VELOCITY || this == FABRIC_PROXY_LITE;
    }

    public String source() {
        return source;
    }
}
