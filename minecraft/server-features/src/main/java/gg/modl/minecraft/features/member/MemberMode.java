package gg.modl.minecraft.features.member;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.MemberConnection;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.RemoteSettings;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.member.MemberSessionListener;
import gg.modl.minecraft.core.network.link.NetworkMemberLink;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.FeaturesReloadStep;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.link.LinkedCoreLink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Supplier;

public final class MemberMode {
    static final String REJECTED_KEY_REASON = "the modl server rejected the server key";

    private final AbstractServerFeatures features;
    private final MemberConnection connection;
    private final FeaturesLifecycle<?> lifecycle;
    private final NetworkLinkSessions sessions;
    private final FeatureSettingsChannel featureSettings;

    private MemberMode(AbstractServerFeatures features, MemberConnection connection, FeaturesLifecycle<?> lifecycle,
                       NetworkLinkSessions sessions, FeatureSettingsChannel featureSettings) {
        this.features = features;
        this.connection = connection;
        this.lifecycle = lifecycle;
        this.sessions = sessions;
        this.featureSettings = featureSettings;
    }

    @Builder(builderMethodName = "starting", buildMethodName = "enable")
    private static <F extends AbstractServerFeatures> MemberMode start(F features, PlatformType platformType,
                                                                       ConnectionConfig config, String configPath,
                                                                       StartupRequest request, PluginLogger logger,
                                                                       boolean debug, FeaturesLifecycle<F> lifecycle,
                                                                       Supplier<RemoteSettings> reloadedRemoteSettings) {
        ServerFeaturesConfig featuresConfig = features.getFeaturesConfig();
        NetworkLinkSessions sessions = new NetworkLinkSessions(features);
        FeatureSettingsChannel featureSettings = new FeatureSettingsChannel(logger);
        MemberConnection connection = MemberConnection.create(config.getRemote(), configPath, request,
                BackendClientIdentity.newBoot(platformType), debug, logger, sessions);
        MemberMode mode = new MemberMode(features, connection, lifecycle, sessions, featureSettings);
        try {
            LinkedCoreLink coreLink = new LinkedCoreLink();
            features.enableMember(BackendTicketCreator.standalone(logger, connection::httpClient),
                    coreLink, featuresConfig::getServerName, sessions::panelUrl);
            NetworkMemberLink link = NetworkMemberLink.builder()
                    .moderation(features.getModerationReconciler())
                    .captures(features.memberReplayCaptures())
                    .statWipes(features.memberStatWipes(connection::httpClient, featuresConfig::getServerName))
                    .featureSettings(featureSettings)
                    .voice(features.memberVoice())
                    .onlinePlayerCount(features::onlinePlayerCount)
                    .serverName(featuresConfig::getServerName)
                    .credentialsRejected(() -> connection.restart(REJECTED_KEY_REASON))
                    .configPath(configPath)
                    .logger(logger)
                    .debugMode(debug)
                    .build();
            coreLink.use(link);
            sessions.use(link);
            featureSettings.bind(features);
            lifecycle.started(features);
            features.addReloadStep(new ConnectionReload(connection, reloadedRemoteSettings));
            connection.start();
        } catch (RuntimeException | LinkageError failure) {
            mode.disable();
            throw failure;
        }
        return mode;
    }

    public void disable() {
        featureSettings.unbind();
        connection.shutdown();
        sessions.shutdown();
        lifecycle.stopped();
        features.disable();
    }

    private static final class ConnectionReload implements FeaturesReloadStep {
        private final MemberConnection connection;
        private final Supplier<RemoteSettings> reloadedRemoteSettings;

        private ConnectionReload(MemberConnection connection, Supplier<RemoteSettings> reloadedRemoteSettings) {
            this.connection = connection;
            this.reloadedRemoteSettings = reloadedRemoteSettings;
        }

        @Override
        public String name() {
            return "connection.yml";
        }

        @Override
        public void reload() {
            connection.reload(reloadedRemoteSettings.get());
        }
    }

    private static final class NetworkLinkSessions implements MemberSessionListener {
        private final AbstractServerFeatures features;
        private volatile @Nullable NetworkMemberLink link;
        private volatile @Nullable String panelUrl;

        private NetworkLinkSessions(AbstractServerFeatures features) {
            this.features = features;
        }

        private void use(NetworkMemberLink link) {
            this.link = link;
        }

        private void shutdown() {
            NetworkMemberLink current = link;
            if (current != null) current.shutdown();
        }

        private Optional<String> panelUrl() {
            return Optional.ofNullable(panelUrl);
        }

        @Override
        public void onConnected(MemberSession session) {
            panelUrl = session.getStartup().getPanelUrl();
            features.uploadReplaysTo(session.getConnections());
            NetworkMemberLink current = link;
            if (current != null) current.connect(session);
        }

        @Override
        public void onDisconnected(MemberSession session) {
            features.stopReplayUploads();
            NetworkMemberLink current = link;
            if (current != null) current.disconnect();
        }

        @Override
        public void onDegraded(String reason) {
        }
    }
}
