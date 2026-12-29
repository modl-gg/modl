package gg.modl.minecraft.features.member;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.MemberConnection;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.connection.config.RemoteSettings;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.network.link.NetworkMemberLink;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.TeardownStack;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.FeaturesReloadStep;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.link.LinkedCoreLink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import gg.modl.update.plugin.PluginServerRole;
import lombok.Builder;

import java.util.Optional;
import java.util.function.Supplier;

public final class MemberMode {
    static final String REJECTED_KEY_REASON = "the modl server rejected the server key";

    private final AbstractServerFeatures features;
    private final FeaturesLifecycle<?> lifecycle;
    private final Runnable unbindSettings;
    private final Runnable endHubLink;
    private final Runnable endConnection;
    private final PluginLogger logger;

    MemberMode(AbstractServerFeatures features, FeaturesLifecycle<?> lifecycle, Runnable unbindSettings,
               Runnable endHubLink, Runnable endConnection, PluginLogger logger) {
        this.features = features;
        this.lifecycle = lifecycle;
        this.unbindSettings = unbindSettings;
        this.endHubLink = endHubLink;
        this.endConnection = endConnection;
        this.logger = logger;
    }

    @Builder(builderMethodName = "starting", buildMethodName = "enable")
    private static <F extends AbstractServerFeatures> MemberMode start(F features, PlatformType platformType,
                                                                       ConnectionConfig config, String configPath,
                                                                       SelfUpdate selfUpdate,
                                                                       StartupRequest request, PluginLogger logger,
                                                                       boolean debug, FeaturesLifecycle<F> lifecycle,
                                                                       Supplier<RemoteSettings> reloadedRemoteSettings,
                                                                       Supplier<Optional<String>> apiKeyOnDisk) {
        ServerFeaturesConfig featuresConfig = features.getFeaturesConfig();
        MemberLinkSessions sessions = new MemberLinkSessions(features::uploadEvidenceTo, features::stopEvidenceUploads);
        FeatureSettingsChannel featureSettings = new FeatureSettingsChannel(logger);
        MemberConnection connection = MemberConnection.create(config.getRemote(), configPath, apiKeyOnDisk,
                request, BackendClientIdentity.newBoot(platformType, PluginServerRole.MEMBER), selfUpdate, debug, logger, sessions);
        MemberMode mode = new MemberMode(features, lifecycle, featureSettings::unbind, sessions::shutdown,
                connection::shutdown, logger);
        try {
            LinkedCoreLink coreLink = new LinkedCoreLink();
            features.enableMember(BackendTicketCreator.standalone(logger, connection::httpClient),
                    coreLink, featuresConfig::getServerName, sessions.panelUrl()::known, connection::httpClient);
            NetworkMemberLink link = NetworkMemberLink.builder()
                    .moderation(features.getModerationReconciler())
                    .captures(features.memberReplayCaptures())
                    .voiceCaptures(features.hostedVoiceCaptures())
                    .statWipes(features.memberStatWipes(connection::httpClient, featuresConfig::getServerName))
                    .featureSettings(featureSettings)
                    .voice(features.memberVoice())
                    .onlinePlayerCount(features::onlinePlayerCount)
                    .serverName(featuresConfig::getServerName)
                    .credentialsRejected(() -> connection.restart(REJECTED_KEY_REASON))
                    .startupOutdated(connection::refreshStartup)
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

    public static StartupFailure failedToStart(Throwable failure) {
        StartupFailure failed = StartupFailure.of("modl failed to start in behind-proxy mode (" + Throwables.describe(failure) + ").",
                "Check the errors above and restart the server.");
        return failure instanceof ConnectionConfigException ? failed.blamingTheHost() : failed;
    }

    public void disable() {
        TeardownStack teardown = new TeardownStack(logger);
        teardown.push("end the connection to the modl server", endConnection);
        teardown.push("stop the server features", features::disable);
        teardown.push("release the server features", lifecycle::stopped);
        teardown.push("end the network link", endHubLink);
        teardown.push("stop taking the panel settings", unbindSettings);
        teardown.unwind();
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
}
