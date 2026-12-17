package gg.modl.minecraft.core.connection;

public enum ForwardingSetting {
    PAPER_VELOCITY("config/paper-global.yml", "proxies.velocity.enabled", ProxyForwarding.VELOCITY),
    LEGACY_PAPER_VELOCITY("paper.yml", "settings.velocity-support.enabled", ProxyForwarding.VELOCITY),
    PAPER_BUNGEECORD("config/paper-global.yml", "proxies.bungee-cord.enabled", ProxyForwarding.BUNGEECORD),
    SPIGOT_BUNGEECORD("spigot.yml", "settings.bungeecord", ProxyForwarding.BUNGEECORD);

    private final String file;
    private final String key;
    private final ProxyForwarding kind;

    ForwardingSetting(String file, String key, ProxyForwarding kind) {
        this.file = file;
        this.key = key;
        this.kind = kind;
    }

    public String file() {
        return file;
    }

    public String key() {
        return key;
    }

    public ProxyForwarding kind() {
        return kind;
    }
}
