package gg.modl.backend.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.RepositoryFiles;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class DockerComposeDefaultsTest {
    @Test
    void hostDockerInternalResolvesOnLinux() throws IOException {
        assertTrue(modlService().get("extra_hosts") instanceof List<?> hosts
            && hosts.contains("host.docker.internal:host-gateway"));
    }

    @Test
    void timeZoneIsPassedThroughWithUtcAsDefault() throws IOException {
        Map<?, ?> environment = (Map<?, ?>) modlService().get("environment");
        assertEquals("${TZ:-UTC}", environment.get("TZ"));
    }

    @Test
    void memoryLimitIsOptional() throws IOException {
        assertEquals("${MODL_MEMORY_LIMIT:-0}", modlService().get("mem_limit"));
    }

    @Test
    void envExampleDocumentsTheDockerDefaults() throws IOException {
        String example = Files.readString(RepositoryFiles.path(".env.example"));
        assertTrue(example.contains("# TZ=UTC"), example);
        assertTrue(example.contains("# MODL_MEMORY_LIMIT="), example);
    }

    @Test
    void imageCarriesTimeZoneData() throws IOException {
        assertTrue(Files.readString(RepositoryFiles.path("Dockerfile")).contains(" tzdata "));
    }

    private static Map<?, ?> modlService() throws IOException {
        try (Reader reader = Files.newBufferedReader(RepositoryFiles.path("docker-compose.yml"))) {
            Map<?, ?> compose = new Yaml().load(reader);
            return (Map<?, ?>) ((Map<?, ?>) compose.get("services")).get("modl");
        }
    }
}
