package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class StandaloneCoreLink implements ConnectionListener {
    static final long REPORT_MILLIS = 1_000L;
    private static final String THREAD_NAME = "modl-network";
    private static final String NO_MEMBER = "";

    private final RealtimeConnection connection;
    private final Platform platform;
    private final FeatureSettingsChannel featureSettings;
    private final PluginLogger logger;
    private final HostedPlayersReporter hostedPlayers;
    private final ScheduledExecutorService scheduler;
    private volatile @Nullable VoiceCaptureHandler captures;

    public StandaloneCoreLink(RealtimeConnection connection, Platform platform, FeatureSettingsChannel featureSettings,
                              PluginLogger logger) {
        this.connection = connection;
        this.platform = platform;
        this.featureSettings = featureSettings;
        this.logger = logger;
        this.hostedPlayers = new HostedPlayersReporter(this::onlinePlayers, connection::send, logger, System::currentTimeMillis);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
    }

    public Runnable install() {
        connection.register(PayloadCase.VOICE_CAPTURE_REQUEST, envelope -> onCaptureRequest(envelope.getVoiceCaptureRequest()));
        connection.register(PayloadCase.NETWORK_RESEND, envelope -> onResend(envelope.getNetworkResend()));
        connection.addListener(this);
        Scheduling.withFixedDelay(scheduler, hostedPlayers::flush, REPORT_MILLIS, REPORT_MILLIS, TimeUnit.MILLISECONDS, logger);
        return scheduler::shutdownNow;
    }

    public Runnable answerCapturesWith(VoiceCaptureHandler handler) {
        captures = handler;
        return () -> captures = null;
    }

    private void onResend(NetworkResendRequest request) {
        if (request.getHostedPlayers()) submit(hostedPlayers::resend);
        submit(featureSettings::resendStatus);
    }

    private void onCaptureRequest(VoiceCaptureRequest request) {
        VoiceCaptureHandler handler = captures;
        if (handler != null) {
            VoiceCaptureReplies.answer(handler, request, connection, logger);
        } else {
            VoiceCaptureReplies.refuse(request, VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED, connection);
        }
    }

    private Map<UUID, String> onlinePlayers() {
        Map<UUID, String> online = new HashMap<>();
        platform.getOnlinePlayers().forEach(player -> online.put(player.getUuid(), NO_MEMBER));
        return online;
    }

    @Override
    public void onConnected(boolean first) {
        submit(hostedPlayers::connected);
    }

    @Override
    public void onDisconnected() {
        submit(hostedPlayers::disconnected);
    }

    @Override
    public void onResyncAdvised() {
    }

    @Override
    public void onReplaced() {
    }

    @Override
    public void onTerminated(TerminationReason reason) {
    }

    private void submit(Runnable task) {
        try {
            scheduler.execute(task);
        } catch (RejectedExecutionException stopped) {
            return;
        }
    }
}
