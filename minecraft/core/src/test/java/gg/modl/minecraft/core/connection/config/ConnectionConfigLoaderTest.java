package gg.modl.minecraft.core.connection.config;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.config.yaml.CoreManagedConfigs;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.PanelLocations;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConnectionConfigLoaderTest {
    @TempDir
    Path dataFolder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void firstStartWritesThePackagedEmbeddedDefaults() throws IOException {
        ConnectionConfig config = loader(PlatformType.SPIGOT, DetectedForwarding.none()).load();

        assertEquals(ConnectionMode.EMBEDDED, config.getMode());
        assertEquals(EmbeddedSettings.DEFAULT_PORT, config.getEmbedded().getPort());
        assertEquals("0.0.0.0", config.getEmbedded().getBindAddress());
        assertEquals(SmtpSettings.DEFAULT_PORT, config.getEmbedded().getSmtp().getPort());
        assertFalse(read(ConnectionConfig.FILE_NAME).contains("bridge"));
        assertEquals(CoreManagedConfigs.CONNECTION.readPackagedDefault(), read(ConnectionConfig.FILE_NAME));
    }

    @Test
    void aCreatedConnectionFileIsReadableOnlyByTheOwner() throws IOException {
        assumeTrue(Files.getFileStore(dataFolder).supportsFileAttributeView(PosixFileAttributeView.class));

        loader(PlatformType.SPIGOT, DetectedForwarding.none()).load();

        assertEquals("rw-------", PosixFilePermissions.toString(
                Files.getPosixFilePermissions(dataFolder.resolve(ConnectionConfig.FILE_NAME))));
    }

    @Test
    void theEmbeddedAiConnectionIsRead() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  ai:", "    provider: \"anthropic\"", "    api-key: \"sk-ant-secret\"",
                "    model: \"claude-model\"", "    base-url: \"\"");

        AiSettings ai = loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getEmbedded().getAi();

        assertEquals("anthropic", ai.getProvider());
        assertEquals("sk-ant-secret", ai.getApiKey());
        assertEquals("claude-model", ai.getModel());
        assertEquals("", ai.getBaseUrl());
        assertFalse(ai.toString().contains("sk-ant-secret"));
    }

    @Test
    void secretsAreReadVerbatimWhileAddressesAreTrimmed() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  smtp:", "    host: \" smtp.example.com \"", "    password: \" s3cret \"");

        SmtpSettings smtp = loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getEmbedded().getSmtp();

        assertEquals(" s3cret ", smtp.getPassword());
        assertEquals("smtp.example.com", smtp.getHost());
    }

    @Test
    void theTunnelListensOnThisMachineAndTrustsItsLocalAgentByDefault() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  bind-address: \"0.0.0.0\"", "  public-url: \"https://panel.example.com\"",
                "  trust-proxy-headers: false", "  trusted-proxy: \"private\"",
                "  tunnel:", "    provider: \"cloudflare\"", "    token: \"eyJhIjoiYSIsInQiOiJ0IiwicyI6InMifQ==\"");

        EmbeddedSettings embedded = loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getEmbedded();

        assertEquals("127.0.0.1", embedded.getBindAddress());
        assertTrue(embedded.isTrustProxyHeaders());
        assertTrue(embedded.trustsOnlyLoopbackProxies());
        assertTrue(embedded.bind().isLoopback());
        assertFalse(embedded.toString().contains("eyJhIjoiYSIsInQiOiJ0IiwicyI6InMifQ=="));
    }

    @Test
    void anotherBindAddressWinsOverTheTunnelDefault() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  bind-address: \"10.0.0.5\"", "  public-url: \"https://panel.example.com\"",
                "  tunnel:", "    provider: \"cloudflare\"", "    token: \"token\"");

        assertEquals("10.0.0.5", loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getEmbedded().getBindAddress());
    }

    @Test
    void anUnknownTunnelProviderIsRefused() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  public-url: \"https://panel.example.com\"",
                "  tunnel:", "    provider: \"ngrok\"", "    token: \"token\"");

        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage()
                .contains("embedded.tunnel.provider must be cloudflare or empty"));
    }

    @Test
    void firstStartBehindAProxyWritesBehindProxyModeAndStartsWithoutAKey() throws IOException {
        ConnectionConfig config = loader(PlatformType.SPIGOT, DetectedForwarding.by(ForwardingSetting.SPIGOT_BUNGEECORD)).load();

        assertEquals(ConnectionMode.BEHIND_PROXY, config.getMode());
        assertFalse(config.getRemote().hasApiKey());
        assertTrue(read(ConnectionConfig.FILE_NAME).contains("mode: behind-proxy"));
        assertTrue(logger.infos().stream().anyMatch(line -> line.contains("(spigot.yml settings.bungeecord)")
                && line.endsWith("was created with mode: behind-proxy.")));
    }

    @Test
    void legacyBridgeOnlyBootConfigBecomesBehindProxyWithoutItsOldKey() throws IOException {
        TempConfigs.write(dataFolder.resolve("boot.yml"),
                "mode: bridge-only", "api-key: \"modl_legacy\"", "proxy-host: \"10.0.0.5\"", "proxy-port: 25591");

        ConnectionConfig config = loader(PlatformType.SPIGOT, DetectedForwarding.none()).load();

        assertEquals(ConnectionMode.BEHIND_PROXY, config.getMode());
        assertEquals("", config.getRemote().getApiKey());
        assertFalse(read(ConnectionConfig.FILE_NAME).contains("modl_legacy"));
        assertFalse(Files.exists(dataFolder.resolve("boot.yml")));
        assertTrue(Files.exists(dataFolder.resolve("boot.yml.old")));
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains("fresh instance")));
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains("remote.api-key")
                && line.contains(PanelLocations.ADD_SERVER)));
    }

    @Test
    void legacyStandaloneBootConfigBecomesEmbedded() throws IOException {
        TempConfigs.write(dataFolder.resolve("boot.yml"), "mode: standalone", "api-key: \"modl_legacy\"");

        ConnectionConfig config = loader(PlatformType.SPIGOT, DetectedForwarding.by(ForwardingSetting.SPIGOT_BUNGEECORD)).load();

        assertEquals(ConnectionMode.EMBEDDED, config.getMode());
        assertEquals("", config.getRemote().getApiKey());
        assertTrue(Files.exists(dataFolder.resolve("boot.yml.old")));
    }

    @Test
    void legacyProxyBootConfigBecomesEmbeddedWithoutABridgePort() throws IOException {
        TempConfigs.write(dataFolder.resolve("boot.yml"), "mode: proxy", "api-key: \"modl_legacy\"", "bridge-port: 25600");

        ConnectionConfig config = loader(PlatformType.VELOCITY, DetectedForwarding.none()).load();

        assertEquals(ConnectionMode.EMBEDDED, config.getMode());
        assertFalse(read(ConnectionConfig.FILE_NAME).contains("25600"));
    }

    @Test
    void newKeysAreMergedIntoAnExistingFileWithoutTouchingValues() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"https://modl.example.com\"", "  api-key: \"modl_remote\"");

        ConnectionConfig config = loader(PlatformType.VELOCITY, DetectedForwarding.none()).load();

        assertEquals(ConnectionMode.REMOTE, config.getMode());
        assertEquals("https://modl.example.com", config.getRemote().getUrl());
        assertEquals("modl_remote", config.getRemote().getApiKey());
        assertTrue(read(ConnectionConfig.FILE_NAME).contains("trusted-proxy:"));
    }

    @Test
    void behindProxyModeIsRejectedOnProxies() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: behind-proxy", "remote:", "  api-key: \"msk_key\"");

        ConnectionConfigException error = assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.BUNGEECORD, DetectedForwarding.none()).load());

        assertTrue(error.getMessage().contains("only for game servers behind a proxy"));
    }

    @Test
    void unknownModesAreRejectedWithTheAllowedValues() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: hybrid");

        ConnectionConfigException error = assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load());

        assertTrue(error.getMessage().contains("embedded, remote, behind-proxy"));
        assertTrue(error.getMessage().contains("hybrid"));
    }

    @Test
    void theRemovedBridgeModeIsRejectedLikeAnyUnknownMode() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: bridge", "bridge:", "  proxy-host: \"10.0.0.5\"", "  api-key: \"modl_key\"");

        ConnectionConfigException error = assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load());

        assertTrue(error.getMessage().contains("embedded, remote, behind-proxy"));
        assertTrue(error.getMessage().contains("'bridge'"));
    }

    @Test
    void remoteModeRequiresAnApiKeyAndAnHttpUrl() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"https://modl.example.com\"", "  api-key: \"\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("remote.api-key"));

        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"ftp://modl.example.com\"", "  api-key: \"modl_key\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("remote.url"));
    }

    @Test
    void invalidNumbersAndPublicUrlsAreRejected() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: embedded", "embedded:", "  port: \"abc\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("embedded.port"));

        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: embedded", "embedded:",
                "  public-url: \"https://panel.example.com/path\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("embedded.public-url"));
    }

    @Test
    void hostNamesWithUnderscoresAreAcceptedEverywhere() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: behind-proxy", "remote:", "  url: \"http://velocity_proxy:8080\"", "  api-key: \"msk_key\"");
        assertEquals("http://velocity_proxy:8080", loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getRemote().getUrl());

        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"http://modl_server:8080\"", "  api-key: \"modl_key\"");
        assertEquals("http://modl_server:8080", loader(PlatformType.SPIGOT, DetectedForwarding.none()).load().getRemote().getUrl());
    }

    @Test
    void invalidHostsAndPortsAreRejectedWithTheKeyThatHoldsThem() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: embedded", "embedded:", "  bind-address: \"bad host\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("embedded.bind-address"));

        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: embedded", "embedded:", "  port: 70000");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.VELOCITY, DetectedForwarding.none()).load()).getMessage().contains("embedded.port"));

        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"http://modl.example.com:0\"", "  api-key: \"modl_key\"");
        assertTrue(assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load()).getMessage().contains("not between 1 and 65535"));
    }

    @Test
    void readingTheApiKeyLeavesTheFileAsTheOwnerWroteIt() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  url: \"http://modl_server:8080\"", "  api-key: \"renewed_key\"");
        String written = read(ConnectionConfig.FILE_NAME);

        assertEquals(Optional.of("renewed_key"), loader(PlatformType.SPIGOT, DetectedForwarding.none()).readRemoteApiKey());
        assertEquals(written, read(ConnectionConfig.FILE_NAME));
        assertTrue(logger.infos().isEmpty() && logger.warnings().isEmpty(), logger.infos() + " " + logger.warnings());
    }

    @Test
    void aConnectionFileMidEditGivesNoApiKeyAndNoNotice() throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME), "mode: remote", "remote:", "  api-key: [broken");

        assertEquals(Optional.empty(), loader(PlatformType.SPIGOT, DetectedForwarding.none()).readRemoteApiKey());
        assertTrue(logger.infos().isEmpty() && logger.warnings().isEmpty(), logger.infos() + " " + logger.warnings());
        Files.delete(dataFolder.resolve(ConnectionConfig.FILE_NAME));
        assertEquals(Optional.empty(), loader(PlatformType.SPIGOT, DetectedForwarding.none()).readRemoteApiKey());
        assertFalse(Files.exists(dataFolder.resolve(ConnectionConfig.FILE_NAME)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"@hunter2", "%hunter2", "*hunter2", "!hunter2", "\"hunter2\\q\"", "\"hunter2\"rest\""})
    void aBrokenSecretIsNamedByItsPositionAndNeverPrinted(String value) throws IOException {
        TempConfigs.write(dataFolder.resolve(ConnectionConfig.FILE_NAME),
                "mode: remote", "remote:", "  api-key: " + value, "  url: \"https://modl.example.com\"");

        ConnectionConfigException refused = assertThrows(ConnectionConfigException.class,
                () -> loader(PlatformType.SPIGOT, DetectedForwarding.none()).load());

        assertTrue(refused.getMessage().matches("connection\\.yml is not valid YAML at line 3, column \\d+"), refused.getMessage());
        assertNull(refused.getCause());
        assertFalse(logger.warnings().toString().contains("hunter2"), logger.warnings().toString());
    }

    @Test
    void aBrokenLegacyFileIsIgnoredWithoutPrintingItsContent() throws IOException {
        TempConfigs.write(dataFolder.resolve(LegacyBootConfig.FILE_NAME), "mode: standalone", "api-key: @hunter2");

        loader(PlatformType.SPIGOT, DetectedForwarding.none()).load();

        assertTrue(logger.warnings().get(0).startsWith("Ignoring an unusable file: boot.yml is not valid YAML at line 2, column "),
                logger.warnings().toString());
        assertFalse(logger.warnings().toString().contains("hunter2"), logger.warnings().toString());
    }

    private ConnectionConfigLoader loader(PlatformType platform, DetectedForwarding forwarding) {
        return new ConnectionConfigLoader(dataFolder, platform, forwarding, logger);
    }

    private String read(String fileName) throws IOException {
        return new String(Files.readAllBytes(dataFolder.resolve(fileName)), StandardCharsets.UTF_8);
    }
}
