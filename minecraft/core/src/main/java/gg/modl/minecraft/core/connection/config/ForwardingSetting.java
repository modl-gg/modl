package gg.modl.minecraft.core.connection.config;

import gg.modl.minecraft.core.connection.ProxyForwarding;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public enum ForwardingSetting {
    PAPER_VELOCITY(ConfigFile.PAPER_GLOBAL, "proxies.velocity.enabled", ProxyForwarding.VELOCITY),
    LEGACY_PAPER_VELOCITY(ConfigFile.LEGACY_PAPER, "settings.velocity-support.enabled", ProxyForwarding.VELOCITY),
    PAPER_BUNGEECORD(ConfigFile.PAPER_GLOBAL, "proxies.bungee-cord.enabled", ProxyForwarding.BUNGEECORD),
    SPIGOT_BUNGEECORD(ConfigFile.SPIGOT, "settings.bungeecord", ProxyForwarding.BUNGEECORD);

    public static final List<ForwardingSetting> IN_PRECEDENCE = Collections.unmodifiableList(
            Arrays.asList(PAPER_VELOCITY, LEGACY_PAPER_VELOCITY, PAPER_BUNGEECORD, SPIGOT_BUNGEECORD));

    private final ConfigFile file;
    private final String key;
    private final ProxyForwarding kind;

    ForwardingSetting(ConfigFile file, String key, ProxyForwarding kind) {
        this.file = file;
        this.key = key;
        this.kind = kind;
    }

    public String file() {
        return file.path;
    }

    public String key() {
        return key;
    }

    public ProxyForwarding kind() {
        return kind;
    }

    public boolean inSpigotConfig() {
        return file == ConfigFile.SPIGOT;
    }

    private enum ConfigFile {
        PAPER_GLOBAL("config/paper-global.yml"),
        LEGACY_PAPER("paper.yml"),
        SPIGOT("spigot.yml");

        private final String path;

        ConfigFile(String path) {
            this.path = path;
        }
    }
}
