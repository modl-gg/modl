package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.voice.format.VoiceCaptureLimits;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class EvidenceCaptureCoordinator implements AutoCloseable {
    public static final long VOICE_WAIT_MILLIS = 20_000L;
    private static final String THREAD_NAME = "modl-evidence";

    private final ScheduledExecutorService scheduler;
    private final EvidenceAttacher attacher;
    private final PluginLogger logger;
    private final boolean ownsScheduler;
    private final long voiceWaitMillis;

    public EvidenceCaptureCoordinator(EvidenceAttacher attacher, PluginLogger logger) {
        this(Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        }), attacher, logger, true, VOICE_WAIT_MILLIS);
    }

    EvidenceCaptureCoordinator(ScheduledExecutorService scheduler, EvidenceAttacher attacher, PluginLogger logger,
                               boolean ownsScheduler, long voiceWaitMillis) {
        this.scheduler = scheduler;
        this.attacher = attacher;
        this.logger = logger;
        this.ownsScheduler = ownsScheduler;
        this.voiceWaitMillis = voiceWaitMillis;
    }

    public Gathering gather(CompletableFuture<@Nullable String> replay, List<CompletableFuture<VoiceClipOutcome>> voice) {
        return new Gathering(replay, voice);
    }

    @Override
    public void close() {
        if (ownsScheduler) scheduler.shutdownNow();
    }

    public final class Gathering {
        private final CompletableFuture<@Nullable String> replay;
        private final List<CompletableFuture<VoiceClipOutcome>> voice = new ArrayList<>();
        private final CompletableFuture<List<String>> voiceInTime = new CompletableFuture<>();
        private final List<CompletableFuture<VoiceClipOutcome>> late = new ArrayList<>();
        private final List<String> overflow = new ArrayList<>();
        private final CompletableFuture<EvidenceCapture> ready;

        private @Nullable ScheduledFuture<?> deadline;

        private Gathering(CompletableFuture<@Nullable String> replay, List<CompletableFuture<VoiceClipOutcome>> clips) {
            this.replay = replay.exceptionally(failure -> null);
            for (CompletableFuture<VoiceClipOutcome> clip : clips) voice.add(clip.exceptionally(failure -> null));
            this.ready = this.replay.thenCombine(voiceInTime, EvidenceCapture::new);
            if (voice.isEmpty()) {
                settleVoice();
                return;
            }
            try {
                expireAt(scheduler.schedule(this::settleVoice, voiceWaitMillis, TimeUnit.MILLISECONDS));
            } catch (RejectedExecutionException stopped) {
                settleVoice();
            }
            Futures.whenComplete(CompletableFuture.allOf(voice.toArray(new CompletableFuture<?>[0])),
                    (done, failure) -> settleVoice(), logger);
        }

        public CompletableFuture<EvidenceCapture> ready() {
            return ready;
        }

        public void ticketCreated(String ticketId) {
            List<CompletableFuture<VoiceClipOutcome>> pending;
            List<String> beyondTheTicket;
            synchronized (this) {
                pending = new ArrayList<>(late);
                beyondTheTicket = new ArrayList<>(overflow);
            }
            for (String clipId : beyondTheTicket) attachLate(ticketId, clipId);
            for (CompletableFuture<VoiceClipOutcome> clip : pending) {
                Futures.whenSucceeded(clip, outcome -> {
                    String clipId = outcome == null ? null : outcome.getClipId();
                    if (clipId != null) attachLate(ticketId, clipId);
                }, logger);
            }
        }

        private synchronized void expireAt(ScheduledFuture<?> scheduled) {
            if (voiceInTime.isDone()) {
                scheduled.cancel(false);
                return;
            }
            deadline = scheduled;
        }

        private synchronized void settleVoice() {
            if (voiceInTime.isDone()) return;
            ScheduledFuture<?> scheduled = deadline;
            if (scheduled != null) scheduled.cancel(false);
            List<String> clipIds = new ArrayList<>();
            for (CompletableFuture<VoiceClipOutcome> clip : voice) {
                if (!clip.isDone()) {
                    late.add(clip);
                    continue;
                }
                VoiceClipOutcome outcome = clip.getNow(null);
                String clipId = outcome == null ? null : outcome.getClipId();
                if (clipId == null || clipIds.contains(clipId) || overflow.contains(clipId)) continue;
                if (clipIds.size() < VoiceCaptureLimits.CLIPS_PER_TICKET) clipIds.add(clipId);
                else overflow.add(clipId);
            }
            voiceInTime.complete(clipIds);
        }

        private void attachLate(String ticketId, String clipId) {
            Futures.whenComplete(attacher.attachVoiceClips(ticketId, Collections.singletonList(clipId)), (done, failure) -> {
                if (failure != null) {
                    logger.warning("[voice] Could not attach a late voice clip to ticket " + ticketId + ": "
                            + Throwables.rootCause(failure).getMessage());
                }
            }, logger);
        }
    }
}
