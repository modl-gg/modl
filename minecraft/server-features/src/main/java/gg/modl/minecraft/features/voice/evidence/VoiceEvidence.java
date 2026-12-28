package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.core.voice.VoicePacketDecryptor;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.minecraft.features.voice.live.LiveSpeechSource;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.recording.BufferRank;
import gg.modl.voice.recording.CaptureSpec;
import gg.modl.voice.recording.CaptureView;
import gg.modl.voice.recording.CapturedVoiceClip;
import gg.modl.voice.recording.MicActivityMeter;
import gg.modl.voice.recording.VoiceCapture;
import gg.modl.voice.recording.VoiceOutput;
import gg.modl.voice.recording.VoiceRecorder;
import gg.modl.voice.recording.VoiceSegment;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class VoiceEvidence implements VoiceEvidenceTap, VoiceExemptions.ExemptionTarget, LiveSpeechSource {
    private static final long MILLIS = 1000L;
    static final long SHED_NOTICE_MILLIS = 60_000L;

    private final VoiceProcessingNotice notice;
    private final Function<UUID, @Nullable String> names;
    private final Predicate<UUID> staffTargeted;
    private final EvidenceShare share;
    private final LocalMediaFiles files;
    private final VoiceClipSender sender;
    private final Supplier<String> serverName;
    private final String minecraftVersion;
    private final Supplier<@Nullable VoicePlugin> voicePlugin;
    private final MicActivityMeter meter;
    private final PluginLogger logger;
    private final LongSupplier clock;
    private final RecentVoiceClips recentClips = new RecentVoiceClips();
    private final Map<UUID, Presence> present = new ConcurrentHashMap<>();
    private final VoiceRecorder recorder;
    private final Object switching = new Object();
    private volatile CaptureState state = CaptureState.OFF;
    private volatile Set<UUID> watched = Collections.emptySet();
    private boolean closed;

    @Builder
    private VoiceEvidence(VoiceProcessingNotice notice, Function<UUID, @Nullable String> names, Predicate<UUID> staffTargeted,
                          EvidenceShare share,
                          LocalMediaFiles files, VoiceClipSender sender, Supplier<String> serverName, String minecraftVersion,
                          Supplier<@Nullable VoicePlugin> voicePlugin, Supplier<@Nullable VoicePacketDecryptor> decryptor,
                          MicActivityMeter meter, PluginLogger logger, LongSupplier clock) {
        this.notice = notice;
        this.names = names;
        this.staffTargeted = staffTargeted;
        this.share = share;
        this.files = files;
        this.sender = sender;
        this.serverName = serverName;
        this.minecraftVersion = minecraftVersion;
        this.voicePlugin = voicePlugin;
        this.meter = meter;
        this.logger = logger;
        this.clock = clock;
        share.request(0L);
        this.recorder = new VoiceRecorder(VoiceEvidenceSettings.OFF.policy(), share, outputOf(files), PluginLogBridge.of(logger), clock);
        this.recorder.decryptor((data, offset, length) -> {
            VoicePacketDecryptor current = decryptor.get();
            if (current == null) throw new IOException("the voice chat plugin offers no decryption");
            return current.decrypt(data, offset, length);
        });
    }

    public void open() {
        recorder.open();
    }

    public void close() {
        synchronized (switching) {
            closed = true;
        }
        recorder.close();
        recentClips.clear();
        present.clear();
        share.request(0L);
    }

    public void apply(VoiceSettings next) {
        synchronized (switching) {
            switchTo(state.withConfigured(VoiceEvidenceSettings.of(next)).withLiveOnly(VoiceEvidenceSettings.liveOnly(next)));
        }
    }

    @Override
    public void listenLive(boolean live) {
        synchronized (switching) {
            switchTo(state.withLive(live));
            if (!live) recorder.forgetOwedSpeech();
        }
    }

    @Override
    public void segmentLengths(long minMs, long maxMs) {
        recorder.segmenter().lengths(minMs, maxMs);
    }

    @Override
    public void watch(Set<UUID> players, boolean everyone) {
        Set<UUID> previous = watched;
        watched = Collections.unmodifiableSet(new HashSet<>(players));
        recorder.watched(players, everyone);
        Set<UUID> changed = new HashSet<>(previous);
        changed.addAll(players);
        for (UUID player : changed) {
            if (previous.contains(player) != players.contains(player)) rerank(player);
        }
    }

    @Override
    public List<VoiceSegment> segments() {
        if (!liveActive()) return Collections.emptyList();
        return recorder.segmenter().poll(clock.getAsLong());
    }

    @Override
    public boolean liveActive() {
        return state.isLiveActive();
    }

    public void voicePluginChanged() {
        synchronized (switching) {
            switchTo(state);
        }
    }

    private void switchTo(CaptureState changed) {
        if (closed) return;
        CaptureState next = changed.withPlugin(voicePlugin.get());
        VoiceEvidenceSettings effective = next.effective();
        if (next.isListening() && !state.isListening()) {
            next = next.withPeriod(state.getPeriod() + 1);
            present.replaceAll((player, presence) -> presence.withExemptionKnown(false));
        }
        state = next;
        share.request(effective.getMemoryShareBytes());
        recorder.policy(effective.policy());
    }

    public boolean active() {
        return state.isCapturing();
    }

    public long listeningPeriod() {
        CaptureState current = state;
        return current.isListening() ? current.getPeriod() : VoiceExemptions.NOT_LISTENING;
    }

    public int memoryShareMb() {
        return (int) (share.limitBytes() / VoiceEvidenceSettings.MEBIBYTE);
    }

    public int sweepFiles() {
        return files.sweep(clock.getAsLong());
    }

    @Override
    public boolean wantsPackets(UUID speaker) {
        CaptureState current = state;
        if (!current.isListening() || !admit(speaker) || recorder.isExempt(speaker)) return false;
        return current.isLiveActive() || recorder.wants(speaker);
    }

    @Override
    public boolean wantsAudience(UUID speaker) {
        return active() && admit(speaker);
    }

    @Override
    public void onPacket(UUID speaker, byte[] data, int flags) {
        CaptureState current = state;
        if (!current.isListening() || !admit(speaker)) return;
        long now = clock.getAsLong();
        recorder.onPacket(speaker, data, 0, data.length, flags, now);
        if (current.isLiveActive() && !recorder.isExempt(speaker)) meter.onPacket(speaker, data.length, now);
    }

    @Override
    public void onAudience(UUID speaker, Collection<UUID> listeners, long groupHash) {
        if (!active() || !admit(speaker)) return;
        UUID[] heard = listeners.toArray(new UUID[0]);
        recorder.onAudienceSample(speaker, clock.getAsLong(), heard, heard.length, groupHash);
    }

    public void playerOnline(UUID player) {
        present.putIfAbsent(player, Presence.UNDECIDED);
    }

    public void playerJoined(UUID player) {
        present.compute(player, (joined, stale) -> {
            endPresence(joined, stale);
            return Presence.UNDECIDED;
        });
    }

    public boolean isPresent(UUID player) {
        return present.containsKey(player);
    }

    public void playerLeft(UUID player) {
        present.compute(player, (left, presence) -> {
            endPresence(left, presence);
            return null;
        });
    }

    private void endPresence(UUID player, @Nullable Presence presence) {
        recorder.exempt(player, false);
        meter.forget(player);
        if (presence != null && presence.isAdmitted()) recorder.departed(player, clock.getAsLong());
    }

    @Override
    public void exempt(UUID player, boolean value) {
        present.computeIfPresent(player, (decided, presence) -> {
            recorder.exempt(decided, value);
            if (value) meter.forget(decided);
            return presence.withExemptionKnown(true);
        });
    }

    public void raiseBuffering(UUID player, VoiceBufferRank rank) {
        if (rank != VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED) return;
        present.computeIfPresent(player, (raised, presence) -> {
            Presence reported = presence.withReported(true);
            recorder.rank(raised, rankOf(raised, reported));
            return reported;
        });
    }

    public void staffTargetChanged(UUID player) {
        rerank(player);
    }

    private void rerank(UUID player) {
        present.computeIfPresent(player, (changed, presence) -> {
            recorder.rank(changed, rankOf(changed, presence));
            return presence;
        });
    }

    public String nameOf(UUID player) {
        String buffered = recorder.nameOf(player);
        if (buffered != null) return buffered;
        String online = names.apply(player);
        return online == null ? player.toString() : online;
    }

    public boolean bufferShed() {
        return state.isListening() && recorder.ranOutOfRoomSince(clock.getAsLong() - SHED_NOTICE_MILLIS);
    }

    private BufferRank rankOf(UUID player, Presence presence) {
        if (staffTargeted.test(player)) return BufferRank.STAFF;
        if (presence.isReported()) return BufferRank.REPORTED;
        return watched.contains(player) ? BufferRank.FLAGGED : BufferRank.EVERYONE;
    }

    public boolean offersCapture(UUID reporter, UUID target) {
        return active() && recorder.offersCapture(reporter, target, clock.getAsLong());
    }

    public VoiceBufferState bufferState(UUID target) {
        if (!active()) return VoiceBufferState.OFF;
        if (recorder.isExempt(target)) return VoiceBufferState.EXEMPT;
        return recorder.buffers(target) ? VoiceBufferState.BUFFERED : VoiceBufferState.NOT_BUFFERED;
    }

    public CompletableFuture<VoiceClipOutcome> capture(VoiceCaptureOrder order, @Nullable String captureRequestId) {
        CaptureState capturing = state;
        VoiceEvidenceSettings current = capturing.getConfigured();
        if (!current.isEvidenceEnabled()) return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED);
        VoicePlugin plugin = capturing.getPlugin();
        if (plugin == null) return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN);
        long untilMs = Math.min(order.getUntilMs(), clock.getAsLong());
        long clipMs = current.getClipSeconds() * MILLIS;
        long windowMs = current.getWindowSeconds() * MILLIS;
        UUID reporter = order.getReporter();
        CaptureView view = viewOf(order, current);
        CompletableFuture<VoiceClipOutcome> outcome = new CompletableFuture<>();
        RecentVoiceClips.Tracked tracked = null;
        if (view == CaptureView.REPORTER && reporter != null) {
            untilMs = endOfLastHeard(recorder.heardSpeech(reporter, order.getTarget(), untilMs - windowMs, untilMs + 1), untilMs, clipMs);
            List<TimeSpan> heard = recorder.heardSpeech(reporter, order.getTarget(), untilMs - clipMs, untilMs + 1);
            synchronized (recentClips) {
                CompletableFuture<VoiceClipOutcome> shared = recentClips.covering(reporter, order.getTarget(), heard, clock.getAsLong(),
                        windowMs);
                if (shared != null) return shared;
                if (!heard.isEmpty()) tracked = recentClips.track(reporter, order.getTarget(), heard, clock.getAsLong(), outcome);
            }
        }
        String namedServer = order.getServerName();
        CaptureSpec spec = CaptureSpec.builder()
                .target(order.getTarget())
                .view(view)
                .reporter(view == CaptureView.REPORTER ? reporter : null)
                .seconds(current.getClipSeconds())
                .untilMs(untilMs)
                .reason(order.getReason())
                .serverName(namedServer == null ? serverName.get() : namedServer)
                .mcVersion(minecraftVersion)
                .voicePlugin(plugin)
                .maxContextSpeakers(view == CaptureView.TARGET_ONLY ? 0 : current.getMaxContextSpeakers())
                .build();
        RecentVoiceClips.Tracked sharedWith = tracked;
        Futures.whenComplete(recorder.capture(spec), (capture, failure) -> {
            if (failure != null || capture == null) {
                logger.warning("[voice] Could not capture the voice of " + order.getTargetName()
                        + (failure == null ? "" : ": " + failure.getMessage()));
                outcome.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED));
                return;
            }
            deliver(order, capture, captureRequestId, spec, outcome, sharedWith);
        }, logger);
        return outcome;
    }

    static long endOfLastHeard(List<TimeSpan> heard, long untilMs, long clipMs) {
        if (heard.isEmpty()) return untilMs;
        TimeSpan last = heard.get(heard.size() - 1);
        return last.startMs() < untilMs - clipMs ? Math.min(last.endMs(), untilMs) : untilMs;
    }

    private void deliver(VoiceCaptureOrder order, VoiceCapture capture, @Nullable String captureRequestId, CaptureSpec spec,
                         CompletableFuture<VoiceClipOutcome> outcome, RecentVoiceClips.@Nullable Tracked tracked) {
        CapturedVoiceClip clip = capture.getClip();
        VoiceCapture.Refusal refusal = capture.getRefusal();
        if (clip == null) {
            outcome.complete(VoiceClipOutcome.refused(refusal == null
                    ? VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED : VoiceRefusals.outcomeOf(refusal)));
            return;
        }
        VoiceClipUploadRequest.Builder request = VoiceClipUploadRequest.newBuilder()
                .setTargetUuid(order.getTarget().toString())
                .setSizeBytes(clip.getSizeBytes())
                .setDurationMs((int) clip.durationMs())
                .setTrackCount(clip.trackCount())
                .setMcVersion(spec.getMcVersion())
                .setServerName(spec.getServerName())
                .setReason(spec.getReason())
                .setVoicePlugin(spec.getVoicePlugin());
        if (captureRequestId != null) request.setCaptureRequestId(captureRequestId);
        CompletableFuture<String> stored = sender.upload(clip.getFile().toFile(), request.build(), clipId -> {
            if (tracked != null) tracked.captured(clip.getManifest());
            outcome.complete(VoiceClipOutcome.captured(clipId));
        });
        Futures.whenComplete(stored, (clipId, failure) -> {
            deleteQuietly(clip);
            if (failure == null && clipId != null) return;
            if (tracked != null) tracked.forget();
            logger.warning("[voice] Voice clip upload failed for " + order.getTargetName()
                    + (failure == null ? "" : ": " + failure.getMessage()));
            outcome.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED));
        }, logger);
    }

    private static VoiceOutput outputOf(LocalMediaFiles files) {
        return new VoiceOutput() {
            @Override
            public Path directory() {
                return files.directory();
            }

            @Override
            public OutputStream create(Path file) throws IOException {
                return files.create(file);
            }
        };
    }

    static CaptureView viewOf(VoiceCaptureOrder order, VoiceEvidenceSettings settings) {
        VoiceCaptureView requested = order.getView();
        if (requested == VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER
                && order.getReason() == VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT && order.getReporter() != null) {
            return CaptureView.REPORTER;
        }
        if (requested == VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION && settings.isConversation()) {
            return CaptureView.CONVERSATION;
        }
        return CaptureView.TARGET_ONLY;
    }

    private boolean admit(UUID speaker) {
        Presence presence = present.get(speaker);
        if (presence == null) return false;
        if (presence.isBufferable()) return true;
        Presence decided = present.computeIfPresent(speaker, this::decideAdmission);
        return decided != null && decided.isBufferable();
    }

    private Presence decideAdmission(UUID speaker, Presence presence) {
        if (presence.isAdmitted() || !presence.isExemptionKnown() || !notice.admitted(speaker) || recorder.isExempt(speaker)) {
            return presence;
        }
        String name = names.apply(speaker);
        if (name == null) return presence;
        recorder.noticed(speaker, name, clock.getAsLong());
        recorder.rank(speaker, rankOf(speaker, presence));
        return presence.withAdmitted(true);
    }

    private void deleteQuietly(CapturedVoiceClip clip) {
        try {
            Files.deleteIfExists(clip.getFile());
        } catch (IOException e) {
            logger.debug("[voice] Could not delete the voice clip file " + clip.getFile() + ": " + e.getMessage());
        }
    }

    private static CompletableFuture<VoiceClipOutcome> refused(VoiceCaptureOutcome outcome) {
        return CompletableFuture.completedFuture(VoiceClipOutcome.refused(outcome));
    }

    Set<UUID> admittedSpeakers() {
        return playersWhere(Presence::isAdmitted);
    }

    Set<UUID> reportedPlayers() {
        return playersWhere(Presence::isReported);
    }

    private Set<UUID> playersWhere(Predicate<Presence> condition) {
        Set<UUID> matching = new HashSet<>();
        for (Map.Entry<UUID, Presence> entry : present.entrySet()) {
            if (condition.test(entry.getValue())) matching.add(entry.getKey());
        }
        return matching;
    }

    @Value
    @With
    private static class CaptureState {
        static final CaptureState OFF = new CaptureState(VoiceEvidenceSettings.OFF, VoiceEvidenceSettings.OFF, false, null,
                VoiceExemptions.NOT_LISTENING);

        VoiceEvidenceSettings configured;
        VoiceEvidenceSettings liveOnly;
        boolean live;
        @Nullable VoicePlugin plugin;
        long period;

        boolean isCapturing() {
            return plugin != null && configured.isEvidenceEnabled();
        }

        boolean isLiveActive() {
            return plugin != null && live;
        }

        boolean isListening() {
            return isCapturing() || isLiveActive();
        }

        VoiceEvidenceSettings effective() {
            if (plugin == null) return VoiceEvidenceSettings.OFF;
            return live && !configured.isEvidenceEnabled() ? liveOnly : configured;
        }
    }

    @Value
    @With
    private static class Presence {
        static final Presence UNDECIDED = new Presence(false, false, false);

        boolean exemptionKnown;
        boolean reported;
        boolean admitted;

        boolean isBufferable() {
            return admitted && exemptionKnown;
        }
    }
}
