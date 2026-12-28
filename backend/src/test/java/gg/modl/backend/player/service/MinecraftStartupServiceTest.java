package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.server.connection.ServerIdentity;
import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.dto.response.StartupView;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.server.connection.ConnectedServerRegistry;
import gg.modl.backend.server.connection.ServerStartupReport;
import gg.modl.backend.serverkey.ServerKeyErrors;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.LatestRelease;
import gg.modl.backend.update.check.PluginReleaseNotice;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.update.ReleaseVersion;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MinecraftStartupServiceTest {
    private static final ServerStartupReport REPORT =
        ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_CORE);
    private static final ServerStartupReport MEMBER_REPORT =
        ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER);
    private static final MinecraftCredential MEMBER_KEY = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");
    private static final ServerIdentity MEMBER = new ServerIdentity(MEMBER_KEY, "boot-1");
    private static final ServerIdentity CORE = new ServerIdentity(MinecraftCredential.instanceKey(), "boot-2");

    private static final String CORE_ID = "8f14e45f-ceea-467f-a8b1-3c5d2e7f9a10";
    private static final String RELEASE_PAGE = "https://github.com/modl-gg/modl/releases/tag/v3.1.0";

    private final ConnectedServerRegistry registry = mock(ConnectedServerRegistry.class);

    @Test
    void aCoreGetsTheSyncTopicsAndTheCoreNetworkTopics() {
        MinecraftStartupService service = service(properties(true));

        StartupView response = service.handleStartup(CORE, REPORT, null);

        assertEquals("https://panel.example.com", response.panelUrl());
        assertNotNull(response.serverInstanceId());
        assertTrue(response.serverInstanceId().length() >= 36);
        assertEquals(true, response.realtimeEnabled());
        assertEquals(true, response.networkHub());
        assertEquals("3.0.2", response.modlVersion());
        assertEquals("3.1.0", response.latestVersion());
        assertEquals(RELEASE_PAGE, response.latestReleaseUrl());
        assertEquals("", response.realtimeUrl());
        assertEquals(1, response.realtimeProtocolVersion());
        assertIterableEquals(
            List.of(
                Topic.TOPIC_MINECRAFT_PERMISSIONS.name(),
                Topic.TOPIC_MINECRAFT_PUNISHMENT_TYPES.name(),
                Topic.TOPIC_MINECRAFT_STAFF_NOTIFICATIONS.name(),
                Topic.TOPIC_MINECRAFT_PUNISHMENTS.name(),
                Topic.TOPIC_MINECRAFT_PLAYER_NOTIFICATIONS.name(),
                Topic.TOPIC_MINECRAFT_STAFF_2FA.name(),
                Topic.TOPIC_NETWORK_MEMBER_ACTIONS.name(),
                Topic.TOPIC_NETWORK_REPLAY_CAPTURE.name(),
                Topic.TOPIC_NETWORK_ROSTER.name(),
                Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS.name(),
                Topic.TOPIC_NETWORK_VOICE.name(),
                Topic.TOPIC_NETWORK_MODERATION_PAGES.name(),
                Topic.TOPIC_MINECRAFT_SERVER_UPDATE.name()
            ),
            response.realtimeTopics()
        );
    }

    @Test
    void aMemberGetsOnlyTheMemberNetworkTopics() {
        StartupView response = service(properties(true)).handleStartup(MEMBER, MEMBER_REPORT, null);

        assertIterableEquals(
            List.of(Topic.TOPIC_NETWORK_MODERATION.name(), Topic.TOPIC_NETWORK_REPLAY_CAPTURE.name(),
                Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS.name(), Topic.TOPIC_NETWORK_VOICE.name(),
                Topic.TOPIC_NETWORK_MODERATION_PAGES.name(),
                Topic.TOPIC_MINECRAFT_SERVER_UPDATE.name()),
            response.realtimeTopics());
    }

    @Test
    void aServerKeyLearnsTheNameTheNetworkKnowsItBy() {
        StartupView response = service(properties(true)).handleStartup(MEMBER, MEMBER_REPORT, null);

        assertEquals("lobby", response.serverKeyName());
    }

    @Test
    void theInstanceKeyCarriesNoNetworkName() {
        StartupView response = service(properties(true)).handleStartup(CORE, REPORT, null);

        assertNull(response.serverKeyName());
    }

    @Test
    void aBehindProxyKeyCannotStartACore() {
        ForbiddenException refused = assertThrows(ForbiddenException.class,
            () -> service(properties(true)).handleStartup(MEMBER, REPORT, null));

        assertEquals(ServerKeyErrors.SCOPE, refused.getMachineCode());
        verify(registry, never()).recordStartup(anyString(), any(), any());
    }

    @Test
    void startupOmitsTopicsAndTheHubWhenRealtimeIsDisabled() {
        MinecraftStartupService service = service(properties(false));

        StartupView response = service.handleStartup(CORE, REPORT, null);

        assertEquals(false, response.realtimeEnabled());
        assertEquals(false, response.networkHub());
        assertIterableEquals(List.of(), response.realtimeTopics());
    }

    @Test
    void theStartingServerIsRegisteredUnderTheInstanceIdItIsGiven() {
        StartupView response = service(properties(true)).handleStartup(CORE, REPORT, null);

        verify(registry).recordStartup(response.serverInstanceId(), CORE, REPORT);
    }

    @Test
    void aServerWhoseLiveSessionHasTheRequestedIdKeepsIt() {
        when(registry.isLive("instance-1", MEMBER_KEY, ServerRole.SERVER_ROLE_MEMBER)).thenReturn(true);

        StartupView response = service(properties(true)).handleStartup(MEMBER, MEMBER_REPORT, "instance-1");

        assertEquals("instance-1", response.serverInstanceId());
        verify(registry).recordStartup("instance-1", MEMBER, MEMBER_REPORT);
    }

    @Test
    void anIdThatIsNotLiveForThisKeyAndRoleIsReplaced() {
        when(registry.isLive("instance-1", TestCredentials.member("survival"), ServerRole.SERVER_ROLE_MEMBER)).thenReturn(true);

        StartupView response = service(properties(true)).handleStartup(MEMBER, MEMBER_REPORT, "instance-1");

        assertNotEquals("instance-1", response.serverInstanceId());
        verify(registry, never()).recordStartup(eq("instance-1"), any(), any());
    }

    @Test
    void aCoreThatStartsAgainKeepsItsIdWithoutALiveSession() {
        MinecraftCredential proxyKey = MinecraftCredential.serverKey(ServerKeyScope.FULL, "key-2", "proxy");

        StartupView response = service(properties(true)).handleStartup(new ServerIdentity(proxyKey, "boot-3"), REPORT, CORE_ID);

        assertEquals(CORE_ID, response.serverInstanceId());
        verify(registry).recordStartup(CORE_ID, new ServerIdentity(proxyKey, "boot-3"), REPORT);
    }

    @Test
    void aMemberCannotTakeTheIdOfACore() {
        when(registry.isLive(CORE_ID, MinecraftCredential.instanceKey(), ServerRole.SERVER_ROLE_CORE)).thenReturn(true);

        StartupView response = service(properties(true)).handleStartup(MEMBER, MEMBER_REPORT, CORE_ID);

        assertNotEquals(CORE_ID, response.serverInstanceId());
        verify(registry, never()).recordStartup(eq(CORE_ID), any(), any());
    }

    @Test
    void aCoreThatNamesNoValidIdGetsANewOne() {
        StartupView response = service(properties(true)).handleStartup(CORE, REPORT, "instance-1");

        assertNotEquals("instance-1", response.serverInstanceId());
        verify(registry).recordStartup(response.serverInstanceId(), CORE, REPORT);
    }

    private MinecraftStartupService service(RealtimeProperties realtimeProperties) {
        PublicUrls publicUrls = mock(PublicUrls.class);
        when(publicUrls.panel()).thenReturn("https://panel.example.com");
        LatestRelease latestRelease = mock(LatestRelease.class);
        when(latestRelease.pluginNotice("3.0.0")).thenReturn(Optional.of(new PluginReleaseNotice("3.1.0", RELEASE_PAGE)));
        return new MinecraftStartupService(publicUrls, realtimeProperties, registry,
            ReleaseBuild.of(ReleaseVersion.parse("3.0.2"), ReleaseVersion.parse("3.0.0")), latestRelease, Clock.systemUTC());
    }

    private RealtimeProperties properties(boolean enabled) {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setEnabled(enabled);
        properties.setProtocolVersion(1);
        return properties;
    }
}
