package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.api.http.request.VoiceSegmentData;
import gg.modl.minecraft.api.http.request.VoiceSegmentData.SpeechSpan;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.recording.VoiceSegment;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public final class LiveSegmentUploader {
    static final int MAX_IN_FLIGHT = 2;
    static final int MAX_PENDING = 8;

    private final Supplier<@Nullable VoiceApi> backend;
    private final Supplier<String> serverName;
    private final String minecraftVersion;
    private final Supplier<@Nullable VoicePlugin> voicePlugin;
    private final PluginLogger logger;
    private final Deque<VoiceSegment> pending = new ArrayDeque<>();
    private int inFlight;
    private boolean stopped;

    public LiveSegmentUploader(Supplier<@Nullable VoiceApi> backend, Supplier<String> serverName, String minecraftVersion,
                               Supplier<@Nullable VoicePlugin> voicePlugin, PluginLogger logger) {
        this.backend = backend;
        this.serverName = serverName;
        this.minecraftVersion = minecraftVersion;
        this.voicePlugin = voicePlugin;
        this.logger = logger;
    }

    public void offer(VoiceSegment segment) {
        synchronized (this) {
            if (stopped) {
                segment.close();
                return;
            }
            pending.addLast(segment);
            if (pending.size() > MAX_PENDING) pending.removeFirst().close();
        }
        sendNext();
    }

    public synchronized void discardPending() {
        for (VoiceSegment segment : pending) segment.close();
        pending.clear();
    }

    public synchronized void stop() {
        stopped = true;
        discardPending();
    }

    private void sendNext() {
        for (VoiceSegment next = takeNext(); next != null; next = takeNext()) send(next);
    }

    private synchronized @Nullable VoiceSegment takeNext() {
        if (inFlight >= MAX_IN_FLIGHT || pending.isEmpty()) return null;
        inFlight++;
        return pending.removeFirst();
    }

    private void send(VoiceSegment segment) {
        Futures.whenComplete(upload(segment), (sent, failure) -> {
            segment.close();
            synchronized (this) {
                inFlight--;
            }
            if (failure != null) logger.debug("[live] A voice segment was not taken: " + failure.getMessage());
            sendNext();
        }, logger);
    }

    private CompletableFuture<Void> upload(VoiceSegment segment) {
        try {
            VoiceApi api = backend.get();
            VoicePlugin plugin = voicePlugin.get();
            if (api == null || plugin == null) return refused(new IllegalStateException("modl is not connected to the panel"));
            return api.uploadVoiceSegment(dataOf(segment, plugin));
        } catch (RuntimeException unavailable) {
            return refused(unavailable);
        }
    }

    private VoiceSegmentData dataOf(VoiceSegment segment, VoicePlugin plugin) {
        List<SpeechSpan> spans = new ArrayList<>(segment.spans().size());
        for (TimeSpan span : segment.spans()) spans.add(new SpeechSpan((int) span.startMs(), (int) span.endMs()));
        return VoiceSegmentData.builder()
                .speaker(segment.speaker())
                .serverName(serverName.get())
                .startedAtMs(segment.startedAtMs())
                .durationMs(segment.durationMs())
                .oggOpus(segment.oggOpus())
                .spans(spans)
                .voicePluginKind(plugin.getKind().name())
                .voicePluginVersion(plugin.getVersion())
                .minecraftVersion(minecraftVersion)
                .build();
    }

    private static CompletableFuture<Void> refused(RuntimeException reason) {
        CompletableFuture<Void> refused = new CompletableFuture<>();
        refused.completeExceptionally(reason);
        return refused;
    }
}
