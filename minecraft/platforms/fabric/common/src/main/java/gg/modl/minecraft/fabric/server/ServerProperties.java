package gg.modl.minecraft.fabric.server;

import gg.modl.minecraft.core.connection.RconPorts;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

public final class ServerProperties {
    static final String SERVER_PORT = "server-port";
    static final String QUERY_ENABLED = "enable-query";
    static final String QUERY_PORT = "query.port";
    static final String MAX_PLAYERS = "max-players";
    static final int DEFAULT_PORT = 25565;
    static final int DEFAULT_MAX_PLAYERS = 20;

    private final Properties properties;

    private ServerProperties(Properties properties) {
        this.properties = properties;
    }

    public static ServerProperties in(Path serverDirectory) {
        Path file = serverDirectory.resolve(RconPorts.SERVER_PROPERTIES);
        Properties properties = new Properties();
        if (!Files.isRegularFile(file)) return new ServerProperties(properties);
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException unreadable) {
            return new ServerProperties(new Properties());
        }
        return new ServerProperties(properties);
    }

    public Set<Integer> gamePorts() {
        Set<Integer> ports = new LinkedHashSet<>();
        int gamePort = port(SERVER_PORT, DEFAULT_PORT);
        if (gamePort > 0) ports.add(gamePort);
        if (Boolean.parseBoolean(properties.getProperty(QUERY_ENABLED, "false").trim())) {
            int queryPort = port(QUERY_PORT, gamePort);
            if (queryPort > 0) ports.add(queryPort);
        }
        return Collections.unmodifiableSet(ports);
    }

    public int maxPlayers() {
        return number(MAX_PLAYERS, DEFAULT_MAX_PLAYERS);
    }

    private int port(String key, int fallback) {
        return number(key, fallback);
    }

    private int number(String key, int fallback) {
        try {
            return Integer.parseInt(properties.getProperty(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }
}
