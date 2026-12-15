package gg.modl.minecraft.core.connection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerPropertiesFileTest {
    @TempDir
    Path server;

    @Test
    void anEnabledRconListenerReportsItsPort() throws IOException {
        assertEquals(Collections.singleton(25580), read("enable-rcon=true", "rcon.port=25580").rconPorts());
        assertEquals(Collections.singleton(ServerPropertiesFile.DEFAULT_RCON_PORT), read("enable-rcon=true").rconPorts());
    }

    @Test
    void aMalformedRconPortFallsBackToTheDefaultLikeTheServerDoes() throws IOException {
        assertEquals(Collections.singleton(ServerPropertiesFile.DEFAULT_RCON_PORT),
                read("enable-rcon=true", "rcon.port=not-a-port").rconPorts());
    }

    @Test
    void aDisabledOrMissingRconListenerReportsNothing() throws IOException {
        assertEquals(Collections.emptySet(), read("enable-rcon=false", "rcon.port=25580").rconPorts());
        assertEquals(Collections.emptySet(), ServerPropertiesFile.in(server.resolve("missing")).rconPorts());
    }

    @Test
    void aServerWithoutPropertiesListensOnTheDefaultPort() {
        assertEquals(Collections.singleton(ServerPropertiesFile.DEFAULT_SERVER_PORT), ServerPropertiesFile.in(server).gamePorts());
    }

    @Test
    void readsTheConfiguredGamePort() throws IOException {
        assertEquals(Collections.singleton(25700), read("server-port=25700").gamePorts());
    }

    @Test
    void includesTheQueryPortOnlyWhileQueryIsEnabled() throws IOException {
        assertEquals(new LinkedHashSet<>(Arrays.asList(25700, 25710)),
                read("server-port=25700", "enable-query=true", "query.port=25710").gamePorts());
        assertEquals(Collections.singleton(25700), read("server-port=25700", "enable-query=false", "query.port=25710").gamePorts());
        assertEquals(Collections.singleton(25700), read("server-port=25700", "enable-query=true").gamePorts());
    }

    @Test
    void aMalformedGamePortFallsBackToTheDefault() throws IOException {
        assertEquals(Collections.singleton(ServerPropertiesFile.DEFAULT_SERVER_PORT), read("server-port=not-a-port").gamePorts());
    }

    @Test
    void readsTheConfiguredPlayerLimit() throws IOException {
        assertEquals(ServerPropertiesFile.DEFAULT_MAX_PLAYERS, ServerPropertiesFile.in(server).maxPlayers());
        assertEquals(64, read("max-players=64").maxPlayers());
        assertEquals(ServerPropertiesFile.DEFAULT_MAX_PLAYERS, read("max-players=many").maxPlayers());
    }

    private ServerPropertiesFile read(String... lines) throws IOException {
        Files.write(server.resolve(ServerPropertiesFile.FILE_NAME), String.join("\n", lines).getBytes(StandardCharsets.ISO_8859_1));
        return ServerPropertiesFile.in(server);
    }
}
