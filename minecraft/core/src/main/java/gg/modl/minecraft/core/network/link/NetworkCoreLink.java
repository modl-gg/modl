package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.network.ActionOrigin;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionExecutor;
import gg.modl.minecraft.core.network.ModerationPublisher;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationStateSink;
import gg.modl.minecraft.core.network.ProxyServerNames;
import gg.modl.minecraft.core.network.SwitchableNetworkAvailability;
import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.Topic;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public final class NetworkCoreLink implements ModerationStateSink, ConnectionListener {
    private static final String THREAD_NAME = "modl-network";

    private final RealtimeConnection connection;
    private final MemberActionExecutor executor;
    private final ModerationPublisher publisher;
    private final SwitchableNetworkAvailability availability;
    private final Platform platform;
    private final FeatureSettingsChannel featureSettings;
    private final ProxyServerNames serverNames;
    private final NetworkRoster roster = new NetworkRoster();
    private final ScheduledExecutorService scheduler;
    private final HostedPlayersReporter hostedPlayers;
    private final ProxyServersReporter proxyServers;
    private final VoiceRosterPublisher voiceRoster;
    private final ModerationStateSender moderationState;
    private final PluginLogger logger;
    private final ChatMuteRoster chatMutes;
    private final AtomicBoolean mutesDue = new AtomicBoolean();
    private final BooleanSupplier replaysEnabled;
    private final BooleanSupplier voiceEvidence;
    private final RecentPlacements placements;
    private volatile @Nullable NetworkReplayService replayService;
    private volatile @Nullable NetworkVoiceCaptureService voiceCaptures;

    @Builder
    private NetworkCoreLink(RealtimeConnection connection, MemberActionExecutor executor, ModerationPublisher publisher,
                            SwitchableNetworkAvailability availability, Platform platform,
                            FeatureSettingsChannel featureSettings, BooleanSupplier replaysEnabled,
                            VoiceMuteRoster voiceMutes, ChatMuteRoster chatMutes, BooleanSupplier voiceEvidence, LongSupplier voiceWindowMillis,
                            PluginLogger logger) {
        this.connection = connection;
        this.chatMutes = chatMutes;
        this.replaysEnabled = replaysEnabled;
        this.voiceEvidence = voiceEvidence;
        this.placements = new RecentPlacements(voiceWindowMillis);
        this.executor = executor;
        this.publisher = publisher;
        this.availability = availability;
        this.platform = platform;
        this.featureSettings = featureSettings;
        this.logger = logger;
        this.serverNames = new ProxyServerNames(platform::proxyBackends, logger);
        ScheduledThreadPoolExecutor networkThread = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        networkThread.setRemoveOnCancelPolicy(true);
        this.scheduler = networkThread;
        this.hostedPlayers = new HostedPlayersReporter(this::onlinePlayers, connection::send, logger,
                System::currentTimeMillis, placements);
        this.proxyServers = new ProxyServersReporter(platform::proxyBackends, connection::send, logger);
        this.voiceRoster = new VoiceRosterPublisher(voiceMutes, chatMutes, connection::send,
                () -> connection.accepts(Topic.TOPIC_NETWORK_VOICE), System::currentTimeMillis, logger);
        this.moderationState = new ModerationStateSender(connection::send,
                () -> connection.accepts(Topic.TOPIC_NETWORK_MODERATION_PAGES), logger);
    }

    public Runnable install(SyncService syncService, PluginServices services) {
        Runnable detach = attach();
        NetworkReplayService replays = new NetworkReplayService(platform, roster, connection::send, replaysEnabled,
                scheduler, System::currentTimeMillis, logger);
        replayService = replays;
        services.setReplayService(replays);
        NetworkVoiceCaptureService voice = new NetworkVoiceCaptureService(roster, placements, connection::send,
                voiceEvidence, () -> connection.accepts(Topic.TOPIC_NETWORK_VOICE), scheduler, System::currentTimeMillis,
                logger);
        voiceCaptures = voice;
        services.setVoiceCaptureService(voice);
        syncService.setStatWipeExecutor(new NetworkStatWipeExecutor(roster, connection::send));
        Runnable stopUsingRoster = availability.use(roster);
        publisher.addSink(this);
        Scheduling.withFixedDelay(scheduler, hostedPlayers::flush, HostedPlayersReporter.FLUSH_INTERVAL_MILLIS,
                HostedPlayersReporter.FLUSH_INTERVAL_MILLIS, TimeUnit.MILLISECONDS, logger);
        Scheduling.withFixedDelay(scheduler, proxyServers::check, ProxyServersReporter.CHECK_INTERVAL_SECONDS,
                ProxyServersReporter.CHECK_INTERVAL_SECONDS, TimeUnit.SECONDS, logger);
        Scheduling.withFixedDelay(scheduler, voiceRoster::tick, VoiceRosterPublisher.COALESCE_MILLIS,
                VoiceRosterPublisher.COALESCE_MILLIS, TimeUnit.MILLISECONDS, logger);
        chatMutes.onChange(this::publishMutesSoon);
        return () -> {
            chatMutes.onChange(() -> { });
            publisher.removeSink(this);
            stopUsingRoster.run();
            syncService.setStatWipeExecutor(null);
            services.setReplayService(null);
            services.setVoiceCaptureService(null);
            detach.run();
            replays.disconnected();
            voice.disconnected();
        };
    }

    Runnable attach() {
        connection.register(PayloadCase.MEMBER_ACTION, envelope -> onMemberAction(envelope.getMemberAction()));
        connection.register(PayloadCase.NETWORK_ROSTER, envelope -> onRoster(envelope.getNetworkRoster()));
        connection.register(PayloadCase.REPLAY_CAPTURE_RESULT, envelope -> {
            NetworkReplayService replays = replayService;
            if (replays != null) replays.onResult(envelope.getReplayCaptureResult());
        });
        connection.register(PayloadCase.VOICE_CAPTURE_RESULT, envelope -> {
            NetworkVoiceCaptureService voice = voiceCaptures;
            if (voice != null) voice.onResult(envelope.getVoiceCaptureResult());
        });
        connection.register(PayloadCase.VOICE_OFFER_ANSWER, envelope -> {
            NetworkVoiceCaptureService voice = voiceCaptures;
            if (voice != null) voice.onOfferAnswer(envelope.getVoiceOfferAnswer());
        });
        connection.register(PayloadCase.VOICE_BUFFER_ANSWER, envelope -> {
            NetworkVoiceCaptureService voice = voiceCaptures;
            if (voice != null) voice.onBufferAnswer(envelope.getVoiceBufferAnswer());
        });
        connection.register(PayloadCase.NETWORK_RESEND, envelope -> onResend(envelope.getNetworkResend()));
        connection.addListener(this);
        return scheduler::shutdownNow;
    }

    @Override
    public void publish(ModerationSnapshot snapshot) {
        moderationState.publish(snapshot);
    }

    @Override
    public void onConnected(boolean first) {
        moderationState.resend();
        submit(hostedPlayers::connected);
        submit(proxyServers::connected);
        submit(voiceRoster::connected);
    }

    @Override
    public void onDisconnected() {
        submit(hostedPlayers::disconnected);
        submit(proxyServers::disconnected);
        submit(voiceRoster::disconnected);
        roster.clear();
        NetworkReplayService replays = replayService;
        if (replays != null) replays.disconnected();
        NetworkVoiceCaptureService voice = voiceCaptures;
        if (voice != null) voice.disconnected();
    }

    @Override
    public void onReplaced() {
    }

    @Override
    public void onTerminated(TerminationReason reason) {
    }

    void onMemberAction(MemberActionRequest request) {
        MemberAction action = MemberActionProtos.fromProto(request);
        executor.submit(action, ActionOrigin.NETWORK, outcome -> connection.send(RealtimeEnvelope.newBuilder()
                .setMemberActionResult(MemberActionProtos.toResult(request.getRequestId(), outcome, action.getActor()))
                .build()));
    }

    void onRoster(NetworkRosterEvent event) {
        roster.replace(event);
        serverNames.warnOnceAboutUnknown(roster.memberNames());
    }

    private void onResend(NetworkResendRequest request) {
        if (request.getHostedPlayers()) submit(hostedPlayers::resend);
        if (request.getModerationState()) submit(moderationState::resend);
        if (request.getVoiceMuteRoster()) submit(voiceRoster::resend);
        submit(featureSettings::resendStatus);
    }

    NetworkRoster roster() {
        return roster;
    }

    private Map<UUID, String> onlinePlayers() {
        Map<UUID, String> online = new HashMap<>();
        platform.getOnlinePlayers().forEach(player -> online.put(player.getUuid(), placementOf(player.getUuid())));
        return online;
    }

    private String placementOf(UUID player) {
        String server = platform.getPlayerServer(player);
        return server == null ? "" : server;
    }

    private void publishMutesSoon() {
        if (!mutesDue.compareAndSet(false, true)) return;
        try {
            ScheduledFuture<?> ignored = scheduler.schedule(() -> {
                mutesDue.set(false);
                voiceRoster.tick();
            }, voiceRoster.millisUntilNextRound(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopped) {
            return;
        }
    }

    private void submit(Runnable task) {
        try {
            scheduler.execute(task);
        } catch (RejectedExecutionException stopped) {
            return;
        }
    }
}
