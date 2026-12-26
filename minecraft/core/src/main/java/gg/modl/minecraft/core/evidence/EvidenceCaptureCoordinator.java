package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.api.MediaKind;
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
    public static final long WAIT_MILLIS = 20_000L;
    private static final String THREAD_NAME = "modl-evidence";

    private final ScheduledExecutorService scheduler;
    private final EvidenceAttacher attacher;
    private final PluginLogger logger;
    private final boolean ownsScheduler;
    private final long waitMillis;

    public EvidenceCaptureCoordinator(EvidenceAttacher attacher, PluginLogger logger) {
        this(Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        }), attacher, logger, true, WAIT_MILLIS);
    }

    EvidenceCaptureCoordinator(ScheduledExecutorService scheduler, EvidenceAttacher attacher, PluginLogger logger,
                               boolean ownsScheduler, long waitMillis) {
        this.scheduler = scheduler;
        this.attacher = attacher;
        this.logger = logger;
        this.ownsScheduler = ownsScheduler;
        this.waitMillis = waitMillis;
    }

    public Gathering gather(CompletableFuture<@Nullable String> replay, List<CompletableFuture<VoiceClipOutcome>> voice) {
        Gathering gathering = new Gathering(replay, voice);
        gathering.start();
        return gathering;
    }

    @Override
    public void close() {
        if (ownsScheduler) scheduler.shutdownNow();
    }

    public final class Gathering {
        private final CompletableFuture<@Nullable String> replay;
        private final List<CompletableFuture<VoiceClipOutcome>> voice = new ArrayList<>();
        private final CompletableFuture<EvidenceCapture> ready = new CompletableFuture<>();
        private final List<CompletableFuture<VoiceClipOutcome>> lateClips = new ArrayList<>();
        private final List<String> overflow = new ArrayList<>();

        private boolean settled;
        private boolean replayLate;
        private @Nullable ScheduledFuture<?> deadline;

        private Gathering(CompletableFuture<@Nullable String> replay, List<CompletableFuture<VoiceClipOutcome>> clips) {
            this.replay = replay.exceptionally(failure -> null);
            for (CompletableFuture<VoiceClipOutcome> clip : clips) voice.add(clip.exceptionally(failure -> null));
        }

        public CompletableFuture<EvidenceCapture> ready() {
            return ready;
        }

        public void ticketCreated(String ticketId) {
            List<CompletableFuture<VoiceClipOutcome>> pendingClips;
            List<String> beyondTheTicket;
            boolean replayPending;
            synchronized (this) {
                pendingClips = new ArrayList<>(lateClips);
                beyondTheTicket = new ArrayList<>(overflow);
                replayPending = replayLate;
            }
            if (replayPending) {
                Futures.whenSucceeded(replay, replayId -> {
                    if (replayId != null) attachLate(ticketId, MediaKind.REPLAY, replayId, "[replay] Could not attach a late replay");
                }, logger);
            }
            for (String clipId : beyondTheTicket) attachLateClip(ticketId, clipId);
            for (CompletableFuture<VoiceClipOutcome> clip : pendingClips) {
                Futures.whenSucceeded(clip, outcome -> {
                    String clipId = outcome == null ? null : outcome.getClipId();
                    if (clipId != null) attachLateClip(ticketId, clipId);
                }, logger);
            }
        }

        private void start() {
            List<CompletableFuture<?>> evidence = new ArrayList<>(voice);
            evidence.add(replay);
            Futures.whenComplete(CompletableFuture.allOf(evidence.toArray(new CompletableFuture<?>[0])),
                    (done, failure) -> settle(), logger);
            if (ready.isDone()) return;
            try {
                expireAt(scheduler.schedule(this::settle, waitMillis, TimeUnit.MILLISECONDS));
            } catch (RejectedExecutionException stopped) {
                settle();
            }
        }

        private synchronized void expireAt(ScheduledFuture<?> scheduled) {
            if (settled) {
                scheduled.cancel(false);
                return;
            }
            deadline = scheduled;
        }

        private void settle() {
            EvidenceCapture capture = captureInTime();
            if (capture != null) ready.complete(capture);
        }

        private synchronized @Nullable EvidenceCapture captureInTime() {
            if (settled) return null;
            settled = true;
            ScheduledFuture<?> scheduled = deadline;
            if (scheduled != null) scheduled.cancel(false);
            replayLate = !replay.isDone();
            return new EvidenceCapture(replayLate ? null : replay.getNow(null), clipsInTime());
        }

        private List<String> clipsInTime() {
            List<String> clipIds = new ArrayList<>();
            for (CompletableFuture<VoiceClipOutcome> clip : voice) {
                if (!clip.isDone()) {
                    lateClips.add(clip);
                    continue;
                }
                VoiceClipOutcome outcome = clip.getNow(null);
                String clipId = outcome == null ? null : outcome.getClipId();
                if (clipId == null || clipIds.contains(clipId) || overflow.contains(clipId)) continue;
                if (clipIds.size() < VoiceCaptureLimits.CLIPS_PER_TICKET) clipIds.add(clipId);
                else overflow.add(clipId);
            }
            return clipIds;
        }

        private void attachLateClip(String ticketId, String clipId) {
            attachLate(ticketId, MediaKind.VOICE, clipId, "[voice] Could not attach a late voice clip");
        }

        private void attachLate(String ticketId, MediaKind kind, String mediaId, String problem) {
            Futures.whenComplete(attacher.attach(ticketId, kind, Collections.singletonList(mediaId)), (done, failure) -> {
                if (failure != null) {
                    logger.warning(problem + " to ticket " + ticketId + ": " + Throwables.rootCause(failure).getMessage());
                }
            }, logger);
        }
    }
}
