package gg.modl.minecraft.spigot.boot;

import org.bukkit.Server;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpigotUpdateSiteTest {
    private static final Path PLUGINS = Paths.get("server", "plugins").toAbsolutePath();

    private final Server server = mock(Server.class);

    @Test
    void theFileToReplaceIsTheOneInThePluginsFolderNotPapersRemappedCopy() {
        assertEquals(PLUGINS.resolve("modl.jar"), SpigotUpdateSite.installedJar(PLUGINS.resolve("modl.jar")));
        assertEquals(PLUGINS.resolve("modl.jar"), SpigotUpdateSite.installedJar(PLUGINS.resolve(".paper-remapped/modl.jar")));
        Path addedOnTheCommandLine = PLUGINS.resolve(".paper-remapped/extra-plugins/modl.jar");
        assertEquals(addedOnTheCommandLine, SpigotUpdateSite.installedJar(addedOnTheCommandLine));
    }

    @Test
    void aServerWithoutAnUpdateFolderHasNone() {
        when(server.getUpdateFolder()).thenReturn("");
        assertEquals(Optional.empty(), site(null).updateFolder());

        when(server.getUpdateFolder()).thenReturn("update");
        when(server.getUpdateFolderFile()).thenReturn(PLUGINS.resolve("update").toFile());
        assertEquals(Optional.of(PLUGINS.resolve("update")), site(null).updateFolder());
    }

    @Test
    void aMissingPacketEventsIsNamedAsMissing() {
        Map<String, String> versions = new HashMap<>(site(null).installedVersions());

        assertEquals(true, versions.containsKey("packetevents"));
        assertEquals(null, versions.get("packetevents"));
        assertEquals("2.15.1", site("2.15.1").installedVersions().get("packetevents"));
        assertFalse(site(null).reloading());
    }

    private SpigotUpdateSite site(String packetEvents) {
        return new SpigotUpdateSite(server, () -> new File("plugins/modl.jar"), () -> packetEvents);
    }
}
