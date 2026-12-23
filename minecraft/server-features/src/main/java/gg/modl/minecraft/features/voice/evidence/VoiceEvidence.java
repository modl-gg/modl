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
import gg.modl.voice.recording.VoiceCapture;
import gg.modl.voice.recording.VoiceOutput;
import gg.modl.voice.recording.VoiceRecorder;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class VoiceEvidence implements VoiceEvidenceTap, VoiceExemptions.ExemptionTarget {
    private static final long MILLIS = 1000L;
    static final long SHED_NOTICE_MILLIS = 60_000L;
    static final int MAX_REPORTED = 4096;

    private final VoiceProcessingNotice notice;
    private final Function<UUID, @Nullable String> names;
    private final EvidenceShare share;
    private final LocalMediaFiles files;
    private final VoiceClipSender sender;
    private final Supplier<String> serverName;
    private final String minecraftVersion;
    private final Supplier<@Nullable VoicePlugin> voicePlugin;
    private final PluginLogger logger;
    private final LongSupplier clock;
    private final RecentVoiceClips recentClips = new RecentVoiceClips();
    private final Set<UUID> admitted = ConcurrentHashMap.newKeySet();
    private final Set<UUID> exempt = ConcurrentHashMap.newKeySet();
    private final Set<UUID> exemptionKnown = ConcurrentHashMap.newKeySet();
    private final Set<UUID> reported = ConcurrentHashMap.newKeySet();
    private volatile Set<UUID> staffTargets = Collections.emptySet();
    private final VoiceRecorder recorder;
    private volatile VoiceEvidenceSettings settings = VoiceEvidenceSettings.OFF;

    @Builder
    private VoiceEvidence(VoiceProcessingNotice notice, Function<UUID, @Nullable String> names, EvidenceShare share,
                          LocalMediaFiles files, VoiceClipSender sender, Supplier<String> serverName, String minecraftVersion,
                          Supplier<@Nullable VoicePlugin> voicePlugin, Supplier<@Nullable VoicePacketDecryptor> decryptor,
                          PluginLogger logger, LongSupplier clock) {
        this.notice = notice;
        this.names = names;
        this.share = share;
        this.files = files;
        this.sender = sender;
        this.serverName = serverName;
        this.minecraftVersion = minecraftVersion;
        this.voicePlugin = voicePlugin;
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
        recorder.close();
        recentClips.clear();
        admitted.clear();
        reported.clear();
        share.request(0L);
    }

    public void apply(VoiceSettings next) {
        VoiceEvidenceSettings applied = VoiceEvidenceSettings.of(next);
        settings = applied;
        share.request(applied.getMemoryShareBytes());
        recorder.policy(applied.policy());
    }

    public boolean active() {
        return settings.isEvidenceEnabled();
    }

    public int memoryShareMb() {
        return (int) (share.limitBytes() / VoiceEvidenceSettings.MEBIBYTE);
    }

    public int sweepFiles() {
        return files.sweep(clock.getAsLong());
    }

    @Override
    public boolean wantsAudience(UUID speaker) {
        return settings.isEvidenceEnabled() && admit(speaker);
    }

    @Override
    public void onPacket(UUID speaker, byte[] data, int flags) {
        if (!settings.isEvidenceEnabled() || !admit(speaker)) return;
        recorder.onPacket(speaker, data, 0, data.length, flags, clock.getAsLong());
    }

    @Override
    public void onAudience(UUID speaker, Collection<UUID> listeners, long groupHash) {
        if (!settings.isEvidenceEnabled() || !admit(speaker)) return;
        UUID[] heard = listeners.toArray(new UUID[0]);
        recorder.onAudienceSample(speaker, clock.getAsLong(), heard, heard.length, groupHash);
    }

    public void playerLeft(UUID player) {
        exemptionKnown.remove(player);
        exempt.remove(player);
        reported.remove(player);
        if (admitted.remove(player)) recorder.departed(player, clock.getAsLong());
    }

    @Override
    public void exempt(UUID player, boolean value) {
        boolean changed = value ? exempt.add(player) : exempt.remove(player);
        if (changed) recorder.exempt(player, value);
        exemptionKnown.add(player);
    }

    public void raiseBuffering(UUID player, VoiceBufferRank rank) {
        if (rank != VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED) return;
        if (reported.size() >= MAX_REPORTED && !reported.contains(player)) return;
        if (reported.add(player)) recorder.rank(player, rankOf(player));
    }

    public void rankStaffTargets(Set<UUID> targets) {
        Set<UUID> previous = staffTargets;
        if (previous.equals(targets)) return;
        Set<UUID> next = Collections.unmodifiableSet(new HashSet<>(targets));
        staffTargets = next;
        Set<UUID> changed = new HashSet<>(previous);
        changed.addAll(next);
        for (UUID player : changed) {
            if (previous.contains(player) != next.contains(player)) recorder.rank(player, rankOf(player));
        }
    }

    public boolean bufferShed() {
        return settings.isEvidenceEnabled() && recorder.ranOutOfRoomSince(clock.getAsLong() - SHED_NOTICE_MILLIS);
    }

    private BufferRank rankOf(UUID player) {
        if (staffTargets.contains(player)) return BufferRank.STAFF;
        return reported.contains(player) ? BufferRank.REPORTED : BufferRank.EVERYONE;
    }

    public boolean offersCapture(UUID reporter, UUID target) {
        return recorder.offersCapture(reporter, target, clock.getAsLong());
    }

    public VoiceBufferState bufferState(UUID target) {
        if (!settings.isEvidenceEnabled()) return VoiceBufferState.OFF;
        if (exempt.contains(target)) return VoiceBufferState.EXEMPT;
        return recorder.buffers(target) ? VoiceBufferState.BUFFERED : VoiceBufferState.NOT_BUFFERED;
    }

    public CompletableFuture<VoiceClipOutcome> capture(VoiceCaptureOrder order, @Nullable String captureRequestId) {
        VoiceEvidenceSettings current = settings;
        if (!current.isEvidenceEnabled()) return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED);
        VoicePlugin plugin = voicePlugin.get();
        if (plugin == null) return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN);
        long untilMs = Math.min(order.getUntilMs(), clock.getAsLong());
        long fromMs = untilMs - current.getClipSeconds() * MILLIS;
        UUID reporter = order.getReporter();
        CaptureView view = viewOf(order, current);
        CompletableFuture<VoiceClipOutcome> outcome = new CompletableFuture<>();
        RecentVoiceClips.Tracked tracked = null;
        if (view == CaptureView.REPORTER && reporter != null) {
            List<TimeSpan> heard = recorder.heardSpeech(reporter, order.getTarget(), fromMs, untilMs + 1);
            synchronized (recentClips) {
                CompletableFuture<VoiceClipOutcome> shared = recentClips.covering(order.getTarget(), heard, clock.getAsLong(),
                        current.getClipSeconds() * MILLIS);
                if (shared != null) return shared;
                if (!heard.isEmpty()) tracked = recentClips.track(order.getTarget(), heard, clock.getAsLong(), outcome);
            }
        }
        CaptureSpec spec = CaptureSpec.builder()
                .target(order.getTarget())
                .view(view)
                .reporter(view == CaptureView.REPORTER ? reporter : null)
                .seconds(current.getClipSeconds())
                .untilMs(untilMs)
                .reason(order.getReason())
                .serverName(serverName.get())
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
        if (order.getReason() == VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG) return CaptureView.TARGET_ONLY;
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
        if (admitted.contains(speaker)) return true;
        if (!notice.admitted(speaker) || !exemptionKnown.contains(speaker) || exempt.contains(speaker)) return false;
        String name = names.apply(speaker);
        if (name == null) return false;
        recorder.noticed(speaker, name);
        recorder.rank(speaker, rankOf(speaker));
        admitted.add(speaker);
        return true;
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
        return Collections.unmodifiableSet(admitted);
    }
}
