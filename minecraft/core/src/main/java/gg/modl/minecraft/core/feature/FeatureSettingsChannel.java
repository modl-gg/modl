package gg.modl.minecraft.core.feature;

import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.RealtimeInbound;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.VoiceSettings;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class FeatureSettingsChannel implements RealtimeInbound {
    private static final String LIVE_SETTINGS_FAILED = "[live] Could not apply the live moderation settings from the panel: ";

    private final PluginLogger logger;
    private final @Nullable BooleanSupplier chatLoggingEnabled;
    private volatile @Nullable FeatureSettingsTarget target;
    private @Nullable RealtimeConnection connection;
    private @Nullable FeatureSettings received;
    private long receivedVersion = Long.MIN_VALUE;
    private @Nullable VoiceSettings receivedVoice;
    private long receivedVoiceVersion = Long.MIN_VALUE;
    private @Nullable FeatureStatus reported;
    private final List<Consumer<LiveSettingsSummary>> liveListeners = new CopyOnWriteArrayList<>();
    private @Nullable LiveSettingsSummary receivedLive;
    private long receivedLiveVersion = Long.MIN_VALUE;
    private LiveWatchListEvent watchList = LiveWatchListEvent.getDefaultInstance();

    public FeatureSettingsChannel(PluginLogger logger) {
        this.logger = logger;
        this.chatLoggingEnabled = null;
    }

    public FeatureSettingsChannel(PluginLogger logger, BooleanSupplier chatLoggingEnabled) {
        this.logger = logger;
        this.chatLoggingEnabled = chatLoggingEnabled;
    }

    public synchronized void attachTo(RealtimeConnection attached) {
        connection = attached;
        reported = null;
        forgetVersions();
        attached.register(PayloadCase.FEATURE_SETTINGS, this);
        attached.register(PayloadCase.LIVE_WATCH_LIST, this);
        attached.addListener(new Reconnects(attached));
    }

    public synchronized void bind(FeatureSettingsTarget bound) {
        target = bound;
        bound.reportStatusTo(this::statusChanged);
        FeatureSettings known = received;
        if (known != null) bound.applyFeatureSettings(known);
        VoiceSettings knownVoice = receivedVoice;
        if (knownVoice != null) bound.applyVoiceSettings(knownVoice);
        LiveSettingsSummary knownLive = receivedLive;
        if (knownLive != null) bound.applyLiveSettings(knownLive);
        bound.applyWatchList(watchList);
        report();
    }

    public synchronized void unbind() {
        target = null;
    }

    public synchronized boolean replaysEnabled() {
        FeatureSettings replays = received;
        return replays != null && replays.isReplaysEnabled();
    }

    public synchronized boolean voiceEvidenceEnabled() {
        VoiceSettings voice = receivedVoice;
        return voice != null && voice.getEvidenceEnabled();
    }

    public synchronized long voiceWindowMillis() {
        VoiceSettings voice = receivedVoice;
        return voice == null ? 0L : voice.getWindowSeconds() * 1000L;
    }

    public Runnable onLiveSettings(Consumer<LiveSettingsSummary> listener) {
        liveListeners.add(listener);
        return () -> liveListeners.remove(listener);
    }

    @Override
    public void receive(RealtimeEnvelope envelope) {
        if (envelope.getPayloadCase() == PayloadCase.LIVE_WATCH_LIST) receiveWatchList(envelope.getLiveWatchList());
        else receiveSettings(envelope.getFeatureSettings());
    }

    private void receiveSettings(FeatureSettingsEvent event) {
        LiveSettingsSummary live = receiveLive(event);
        if (live != null) {
            notifyLive(live);
            applyLive(bound -> bound.applyLiveSettings(live));
        }
        VoiceSettings voice = receiveSections(event);
        if (voice == null) return;
        FeatureSettingsTarget current = target;
        if (current == null) return;
        try {
            current.applyVoiceSettings(voice);
        } catch (RuntimeException failure) {
            logger.warning("[voice] Could not apply the voice settings from the panel: " + failure.getMessage());
        }
    }

    private void receiveWatchList(LiveWatchListEvent next) {
        synchronized (this) {
            if (Long.compareUnsigned(next.getRevision(), watchList.getRevision()) < 0) return;
            watchList = next;
        }
        applyLive(bound -> bound.applyWatchList(next));
    }

    private void applyLive(Consumer<FeatureSettingsTarget> change) {
        FeatureSettingsTarget current = target;
        if (current == null) return;
        try {
            change.accept(current);
        } catch (RuntimeException failure) {
            logger.warning(LIVE_SETTINGS_FAILED + failure.getMessage());
        }
    }

    private synchronized @Nullable LiveSettingsSummary receiveLive(FeatureSettingsEvent event) {
        if (!event.hasLive() || event.getLive().getVersion() < receivedLiveVersion) return null;
        receivedLiveVersion = event.getLive().getVersion();
        receivedLive = event.getLive();
        return receivedLive;
    }

    private void notifyLive(LiveSettingsSummary live) {
        for (Consumer<LiveSettingsSummary> listener : liveListeners) {
            try {
                listener.accept(live);
            } catch (RuntimeException failure) {
                logger.warning(LIVE_SETTINGS_FAILED + failure.getMessage());
            }
        }
    }

    private synchronized @Nullable VoiceSettings receiveSections(FeatureSettingsEvent event) {
        if (event.hasReplays() && event.getVersion() >= receivedVersion) applyReplays(event);
        if (!event.hasVoice() || event.getVoice().getVersion() < receivedVoiceVersion) return null;
        receivedVoiceVersion = event.getVoice().getVersion();
        receivedVoice = event.getVoice();
        return receivedVoice;
    }

    private void applyReplays(FeatureSettingsEvent event) {
        FeatureSettings settings = FeatureSettings.fromProto(event.getReplays());
        receivedVersion = event.getVersion();
        received = settings;
        FeatureSettingsTarget current = target;
        if (current == null) return;
        try {
            current.applyFeatureSettings(settings);
        } catch (RuntimeException failure) {
            logger.warning("[replay] Could not apply the replay settings from the panel: " + failure.getMessage());
        }
    }

    private void forgetVersions() {
        receivedVersion = Long.MIN_VALUE;
        receivedVoiceVersion = Long.MIN_VALUE;
        receivedLiveVersion = Long.MIN_VALUE;
    }

    public void statusChanged() {
        report();
    }

    public synchronized void resendStatus() {
        reported = null;
        report();
    }

    private synchronized void report() {
        FeatureSettingsTarget current = target;
        RealtimeConnection open = connection;
        BooleanSupplier chatLogging = chatLoggingEnabled;
        if (open == null || !open.isConnected() || (current == null && chatLogging == null)) return;
        try {
            FeatureStatus status = (current != null ? current.featureStatus() : FeatureStatus.WITHOUT_SERVER_FEATURES)
                    .withChatLogging(chatLogging != null && chatLogging.getAsBoolean());
            if (reported != null && reported.equals(status)) return;
            if (open.send(RealtimeEnvelope.newBuilder().setFeatureStatus(status.toProto()).build())) reported = status;
        } catch (RuntimeException failure) {
            logger.debug("[replay] Could not report the replay and anticheat status: " + failure);
        }
    }

    private void connected(RealtimeConnection which) {
        synchronized (this) {
            if (which != connection) return;
            reported = null;
            forgetVersions();
            watchList = LiveWatchListEvent.getDefaultInstance();
            report();
        }
        applyLive(bound -> bound.applyWatchList(LiveWatchListEvent.getDefaultInstance()));
    }

    private final class Reconnects implements ConnectionListener {
        private final RealtimeConnection which;

        private Reconnects(RealtimeConnection which) {
            this.which = which;
        }

        @Override
        public void onConnected(boolean first) {
            connected(which);
        }

        @Override
        public void onDisconnected() {
        }

        @Override
        public void onReplaced() {
        }

        @Override
        public void onTerminated(TerminationReason reason) {
        }
    }
}
