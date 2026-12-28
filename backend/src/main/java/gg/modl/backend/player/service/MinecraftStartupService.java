package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.backend.player.dto.response.StartupView;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.server.connection.ConnectedServerRegistry;
import gg.modl.backend.server.connection.ServerIdentity;
import gg.modl.backend.server.connection.ServerStartupReport;
import gg.modl.backend.serverkey.ServerKeyErrors;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.LatestRelease;
import gg.modl.backend.update.check.PluginReleaseNotice;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MinecraftStartupService {
    private static final String DERIVED_REALTIME_URL = "";

    private final PublicUrls publicUrls;
    private final RealtimeProperties realtimeProperties;
    private final ConnectedServerRegistry connectedServerRegistry;
    private final ReleaseBuild releaseBuild;
    private final LatestRelease latestRelease;
    private final Clock clock;

    public StartupView handleStartup(ServerIdentity identity, ServerStartupReport report, @Nullable String requestedInstanceId) {
        MinecraftCredential credential = identity.credential();
        ServerRole role = NetworkRolePolicy.admittedRole(credential, report.role())
            .orElseThrow(() -> new ForbiddenException(NetworkRolePolicy.MEMBER_KEY_AS_CORE, ServerKeyErrors.SCOPE));
        String serverInstanceId = instanceIdFor(credential, role, requestedInstanceId);
        connectedServerRegistry.recordStartup(serverInstanceId, identity, report.admittedAs(role));

        boolean realtimeEnabled = realtimeProperties.isEnabled();
        Optional<PluginReleaseNotice> release = latestRelease.pluginNotice(report.pluginVersion());
        return new StartupView(
            publicUrls.panel(),
            clock.instant().toString(),
            serverInstanceId,
            credential.keyName(),
            realtimeEnabled,
            DERIVED_REALTIME_URL,
            realtimeProperties.getProtocolVersion(),
            realtimeEnabled ? topicNames(role) : List.of(),
            realtimeEnabled,
            releaseBuild.versionText(),
            release.map(PluginReleaseNotice::version).orElse(null),
            release.map(PluginReleaseNotice::releaseUrl).orElse(null));
    }

    private String instanceIdFor(MinecraftCredential credential, ServerRole role, @Nullable String requested) {
        Optional<String> kept = role == ServerRole.SERVER_ROLE_MEMBER
            ? liveMemberId(credential, requested)
            : UuidUtils.parse(requested).map(UUID::toString);
        return kept.orElseGet(() -> UUID.randomUUID().toString());
    }

    private Optional<String> liveMemberId(MinecraftCredential credential, @Nullable String requested) {
        return Optional.ofNullable(requested)
            .filter(id -> connectedServerRegistry.isLive(id, credential, ServerRole.SERVER_ROLE_MEMBER));
    }

    private static List<String> topicNames(ServerRole role) {
        return NetworkRolePolicy.topicsFor(role).stream()
            .map(Topic::name)
            .toList();
    }
}
