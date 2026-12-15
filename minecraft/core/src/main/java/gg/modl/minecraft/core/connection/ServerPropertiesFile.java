package gg.modl.minecraft.core.connection;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

public final class ServerPropertiesFile {
    static final String FILE_NAME = "server.properties";
    static final String RCON_PORT = "rcon.port";
    static final String RCON_ENABLED = "enable-rcon";
    static final String SERVER_PORT = "server-port";
    static final String QUERY_ENABLED = "enable-query";
    static final String QUERY_PORT = "query.port";
    static final String MAX_PLAYERS = "max-players";
    static final int DEFAULT_RCON_PORT = 25575;
    static final int DEFAULT_SERVER_PORT = 25565;
    static final int DEFAULT_MAX_PLAYERS = 20;

    private final Properties properties;

    private ServerPropertiesFile(Properties properties) {
        this.properties = properties;
    }

    public static ServerPropertiesFile in(Path serverDirectory) {
        Path file = serverDirectory.resolve(FILE_NAME);
        return new ServerPropertiesFile(Files.isRegularFile(file) ? read(file) : new Properties());
    }

    private static Properties read(Path file) {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            properties.load(reader);
            return properties;
        } catch (IOException | IllegalArgumentException unreadable) {
            return new Properties();
        }
    }

    public Set<Integer> rconPorts() {
        if (!enabled(RCON_ENABLED)) return Collections.emptySet();
        return Collections.singleton(number(RCON_PORT, DEFAULT_RCON_PORT));
    }

    public Set<Integer> gamePorts() {
        Set<Integer> ports = new LinkedHashSet<>();
        int gamePort = number(SERVER_PORT, DEFAULT_SERVER_PORT);
        if (gamePort > 0) ports.add(gamePort);
        if (enabled(QUERY_ENABLED)) {
            int queryPort = number(QUERY_PORT, gamePort);
            if (queryPort > 0) ports.add(queryPort);
        }
        return Collections.unmodifiableSet(ports);
    }

    public int maxPlayers() {
        return number(MAX_PLAYERS, DEFAULT_MAX_PLAYERS);
    }

    private boolean enabled(String key) {
        return Boolean.parseBoolean(properties.getProperty(key, "false").trim());
    }

    private int number(String key, int fallback) {
        try {
            return Integer.parseInt(properties.getProperty(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }
}
