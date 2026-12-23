package gg.modl.minecraft.core.feature;

import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.RealtimeInbound;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.VoiceSettings;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class FeatureSettingsChannel implements RealtimeInbound {
    private final PluginLogger logger;
    private volatile @Nullable FeatureSettingsTarget target;
    private @Nullable RealtimeConnection connection;
    private final List<Consumer<VoiceSettings>> voiceListeners = new CopyOnWriteArrayList<>();
    private @Nullable FeatureSettings received;
    private long receivedVersion = Long.MIN_VALUE;
    private @Nullable VoiceSettings receivedVoice;
    private long receivedVoiceVersion = Long.MIN_VALUE;
    private @Nullable FeatureStatus reported;

    public FeatureSettingsChannel(PluginLogger logger) {
        this.logger = logger;
    }

    public synchronized void attachTo(RealtimeConnection attached) {
        connection = attached;
        reported = null;
        forgetVersions();
        attached.register(PayloadCase.FEATURE_SETTINGS, this);
        attached.addListener(new Reconnects(attached));
    }

    public synchronized void bind(FeatureSettingsTarget bound) {
        target = bound;
        bound.reportStatusTo(this::statusChanged);
        FeatureSettings known = received;
        if (known != null) bound.applyFeatureSettings(known);
        VoiceSettings knownVoice = receivedVoice;
        if (knownVoice != null) bound.applyVoiceSettings(knownVoice);
        report();
    }

    public synchronized void unbind() {
        target = null;
    }

    public synchronized @Nullable VoiceSettings voiceSettings() {
        return receivedVoice;
    }

    public Runnable onVoiceSettings(Consumer<VoiceSettings> listener) {
        voiceListeners.add(listener);
        return () -> voiceListeners.remove(listener);
    }

    @Override
    public void receive(RealtimeEnvelope envelope) {
        FeatureSettingsEvent event = envelope.getFeatureSettings();
        VoiceSettings voice = receiveSections(event);
        if (voice == null) return;
        FeatureSettingsTarget current = target;
        if (current != null) deliverVoice(() -> current.applyVoiceSettings(voice));
        for (Consumer<VoiceSettings> listener : voiceListeners) deliverVoice(() -> listener.accept(voice));
    }

    private void deliverVoice(Runnable delivery) {
        try {
            delivery.run();
        } catch (RuntimeException failure) {
            logger.warning("[voice] Could not apply the voice settings from the panel: " + failure.getMessage());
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
    }

    public void statusChanged() {
        report();
    }

    private synchronized void report() {
        FeatureSettingsTarget current = target;
        RealtimeConnection open = connection;
        if (current == null || open == null || !open.isConnected()) return;
        try {
            FeatureStatus status = current.featureStatus();
            if (reported != null && reported.equals(status)) return;
            if (open.send(RealtimeEnvelope.newBuilder().setFeatureStatus(status.toProto()).build())) reported = status;
        } catch (RuntimeException failure) {
            logger.debug("[replay] Could not report the replay and anticheat status: " + failure);
        }
    }

    private synchronized void connected(RealtimeConnection which) {
        if (which != connection) return;
        reported = null;
        forgetVersions();
        report();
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
        public void onResyncAdvised() {
        }

        @Override
        public void onReplaced() {
        }

        @Override
        public void onTerminated(TerminationReason reason) {
        }
    }
}
