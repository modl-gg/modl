package gg.modl.minecraft.fabric.server;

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

class ServerPropertiesTest {
    @TempDir
    Path server;

    @Test
    void aServerWithoutPropertiesListensOnTheDefaultPort() {
        assertEquals(Collections.singleton(ServerProperties.DEFAULT_PORT), ServerProperties.in(server).gamePorts());
    }

    @Test
    void readsTheConfiguredGamePort() throws IOException {
        write("server-port=25700\n");

        assertEquals(Collections.singleton(25700), ServerProperties.in(server).gamePorts());
    }

    @Test
    void includesTheQueryPortOnlyWhileQueryIsEnabled() throws IOException {
        write("server-port=25700\nenable-query=true\nquery.port=25710\n");
        assertEquals(new LinkedHashSet<>(Arrays.asList(25700, 25710)), ServerProperties.in(server).gamePorts());

        write("server-port=25700\nenable-query=false\nquery.port=25710\n");
        assertEquals(Collections.singleton(25700), ServerProperties.in(server).gamePorts());
    }

    @Test
    void aMalformedPortFallsBackToTheDefault() throws IOException {
        write("server-port=not-a-port\n");

        assertEquals(Collections.singleton(ServerProperties.DEFAULT_PORT), ServerProperties.in(server).gamePorts());
    }

    @Test
    void readsTheConfiguredPlayerLimit() throws IOException {
        assertEquals(ServerProperties.DEFAULT_MAX_PLAYERS, ServerProperties.in(server).maxPlayers());

        write("max-players=64\n");

        assertEquals(64, ServerProperties.in(server).maxPlayers());
    }

    private void write(String content) throws IOException {
        Files.write(server.resolve("server.properties"), content.getBytes(StandardCharsets.ISO_8859_1));
    }
}
