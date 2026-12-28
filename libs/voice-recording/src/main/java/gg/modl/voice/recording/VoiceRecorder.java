package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceFormatException;
import gg.modl.voice.format.VoiceLimits;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class VoiceRecorder implements AutoCloseable {
    public static final long NO_GROUP = 0L;
    public static final int MAX_PENDING_CAPTURES = 2;
    static final String PARTIAL_EXTENSION = ".partial";
    static final long COMPOSE_WORKING_BYTES = 1024L * 1024;
    private static final int MAX_IDLE_SLABS = 16;
    private static final long MAINTENANCE_PERIOD_MS = 1_000L;
    static final long ADMISSION_BACKOFF_MS = 1_000L;
    private static final long SHUTDOWN_DEADLINE_MS = 5_000L;

    private final EvidenceShare share;
    private final SlabPool pool;
    private final VoiceOutput output;
    private final Logger logger;
    private final LongSupplier clock;
    private final ClipComposer composer;
    private final UtteranceSegmenter segmenter;
    private final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();
    private final Set<UUID> exempt = ConcurrentHashMap.newKeySet();
    private final Map<Long, CompletableFuture<VoiceCapture>> pending = new ConcurrentHashMap<>();
    private final Object admission = new Object();
    private final ThreadPoolExecutor writer;
    private final ScheduledExecutorService maintenance;
    private final AtomicInteger nextCapture = new AtomicInteger();
    private volatile VoicePolicy policy;
    private volatile WatchList watchList = WatchList.EMPTY;
    private volatile @Nullable PacketDecryptor decryptor;
    private volatile boolean closed;
    private @Nullable ScheduledFuture<?> maintenanceTask;
    private int rings;
    private long outOfRoomAtMs = Long.MIN_VALUE;

    public VoiceRecorder(VoicePolicy policy, EvidenceShare share, VoiceOutput output, Logger logger, LongSupplier clock) {
        this.policy = policy;
        this.share = share;
        this.pool = new SlabPool(share, MAX_IDLE_SLABS);
        this.output = output;
        this.logger = logger;
        this.clock = clock;
        this.composer = new ClipComposer(logger);
        this.writer = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(MAX_PENDING_CAPTURES - 1), threads("modl-voice-writer"));
        this.writer.allowCoreThreadTimeOut(true);
        this.maintenance = Executors.newSingleThreadScheduledExecutor(threads("modl-voice-maintenance"));
        this.segmenter = new UtteranceSegmenter(this);
    }

    public void open() {
        maintenanceTask = maintenance.scheduleWithFixedDelay(() -> {
            try {
                maintain(clock.getAsLong());
            } catch (RuntimeException e) {
                logger.log(Level.FINE, "[voice] Voice maintenance failed", e);
            }
        }, MAINTENANCE_PERIOD_MS, MAINTENANCE_PERIOD_MS, TimeUnit.MILLISECONDS);
    }

    public void policy(VoicePolicy next) {
        VoicePolicy previous = policy;
        policy = next;
        if (previous.windowMs() != next.windowMs()) {
            for (Speaker speaker : speakers.values()) {
                SpeakerRing ring = speaker.ring();
                if (ring != null) ring.window(next.windowMs());
            }
        }
    }

    public VoicePolicy policy() {
        return policy;
    }

    public void watched(Set<UUID> players, boolean everyone) {
        synchronized (admission) {
            watchList = watchList.next(players, everyone, clock.getAsLong());
        }
    }

    public void forgetOwedSpeech() {
        for (Speaker speaker : speakers.values()) speaker.forgetOwedSpeech();
    }

    public void decryptor(@Nullable PacketDecryptor next) {
        decryptor = next;
    }

    public void noticed(UUID speaker, String name, long nowMs) {
        synchronized (admission) {
            Speaker existing = speakers.get(speaker);
            if (existing != null) {
                existing.name(name);
                existing.rejoin();
                return;
            }
            speakers.put(speaker, new Speaker(speaker, name, share, nowMs));
        }
    }

    public @Nullable String nameOf(UUID speaker) {
        Speaker existing = speakers.get(speaker);
        return existing == null ? null : existing.name();
    }

    public void departed(UUID speaker, long nowMs) {
        Speaker existing = speakers.get(speaker);
        if (existing == null) return;
        long watchedSince = watchList.since(existing);
        if (watchedSince < nowMs && existing.ring() != null) existing.owe(new TimeSpan(watchedSince, nowMs));
        existing.depart(nowMs);
    }

    public void exempt(UUID speaker, boolean value) {
        if (!value) {
            exempt.remove(speaker);
            return;
        }
        synchronized (admission) {
            exempt.add(speaker);
            Speaker existing = speakers.get(speaker);
            if (existing != null) shed(existing);
        }
    }

    public boolean isExempt(UUID speaker) {
        return exempt.contains(speaker);
    }

    public void rank(UUID speaker, BufferRank rank) {
        Speaker existing = speakers.get(speaker);
        if (existing != null) existing.rank(rank);
    }

    public void forget(UUID speaker) {
        synchronized (admission) {
            exempt.remove(speaker);
            Speaker removed = speakers.remove(speaker);
            if (removed != null) shed(removed);
        }
    }

    public boolean wants(UUID speaker) {
        if (closed || exempt.contains(speaker)) return false;
        Speaker known = speakers.get(speaker);
        return known != null && !known.departed() && wanted(known);
    }

    public void onPacket(UUID speakerId, byte[] data, int offset, int length, int flags, long nowMs) {
        if (closed || exempt.contains(speakerId)) return;
        Speaker speaker = speakers.get(speakerId);
        if (speaker == null || speaker.departed() || !wanted(speaker)) return;
        if (length <= 0 || length > VoiceLimits.MAX_PLASMO_PACKET_BYTES) return;
        SpeakerRing ring = speaker.ring();
        if (ring == null) {
            if (speaker.backingOff(nowMs)) return;
            ring = admit(speaker, nowMs);
            if (ring == null) return;
        }
        SpeakerRing.Append appended = ring.append(nowMs, flags, data, offset, length);
        if (appended == SpeakerRing.Append.NO_ROOM && !speaker.backingOff(nowMs)) {
            appended = appendWhenFull(speaker, ring, data, offset, length, flags, nowMs);
        }
        if (appended == SpeakerRing.Append.APPENDED) speaker.spoke(nowMs);
    }

    public void onAudienceSample(UUID speakerId, long nowMs, UUID[] listeners, int count) {
        onAudienceSample(speakerId, nowMs, listeners, count, NO_GROUP);
    }

    public void onAudienceSample(UUID speakerId, long nowMs, UUID[] listeners, int count, long groupHash) {
        if (closed || exempt.contains(speakerId)) return;
        Speaker speaker = speakers.get(speakerId);
        if (speaker == null || speaker.departed() || !wanted(speaker)) return;
        if (speaker.ring() == null) speaker.audience().latestOnly(nowMs, listeners, count, groupHash);
        else speaker.audience().add(nowMs, listeners, count, groupHash);
    }

    public boolean offersCapture(UUID reporter, UUID target, long nowMs) {
        if (closed || !policy.isEvidenceEnabled() || exempt.contains(target)) return false;
        return !heardSpeech(reporter, target, nowMs - policy.windowMs(), nowMs + 1).isEmpty();
    }

    public boolean buffers(UUID speaker) {
        Speaker known = speakers.get(speaker);
        return known != null && known.ring() != null && !exempt.contains(speaker);
    }

    public List<TimeSpan> heardSpeech(UUID listener, UUID target, long fromMs, long toMs) {
        Speaker speaker = speakers.get(target);
        SpeakerRing ring = speaker == null ? null : speaker.ring();
        if (speaker == null || ring == null || toMs <= fromMs) return Collections.emptyList();
        SpeechSpans spans = new SpeechSpans(fromMs);
        ring.visit(fromMs, toMs, spans);
        List<TimeSpan> heard = AudienceIntervals.heardBy(speaker.audience().between(fromMs, toMs), listener, fromMs, toMs);
        return Collections.unmodifiableList(Intervals.intersect(spans.spans(), heard));
    }

    public CompletableFuture<VoiceCapture> capture(CaptureSpec spec) {
        if (closed) return refused(VoiceCapture.Refusal.STOPPED);
        if (!policy.isEvidenceEnabled()) return refused(VoiceCapture.Refusal.DISABLED);
        if (exempt.contains(spec.getTarget())) return refused(VoiceCapture.Refusal.EXEMPT);
        if (spec.getSeconds() < 1 || spec.getSeconds() * 1000L > VoiceLimits.MAX_DURATION_MS) throw new IllegalArgumentException("seconds " + spec.getSeconds());
        if (spec.getView() == CaptureView.REPORTER && spec.getReporter() == null) throw new IllegalArgumentException("A reporter view needs a reporter");
        if (spec.getView() == CaptureView.REPORTER && spec.getReason() != VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT) {
            throw new IllegalArgumentException("A reporter view is only for reports");
        }
        Speaker target = speakers.get(spec.getTarget());
        if (target == null || target.ring() == null) return refused(VoiceCapture.Refusal.NOT_BUFFERED);
        long fromMs = spec.fromMs();
        long toMs = spec.getUntilMs();
        CaptureMaterial material = CaptureMaterial.collect(target, candidates(spec, target, fromMs, toMs), fromMs, toMs);
        CompletableFuture<VoiceCapture> result = new CompletableFuture<>();
        long id = nextCapture.incrementAndGet();
        pending.put(id, result);
        try {
            writer.execute(() -> write(spec, material, id, result));
        } catch (RejectedExecutionException e) {
            material.release();
            finish(id, result, VoiceCapture.refused(closed ? VoiceCapture.Refusal.STOPPED : VoiceCapture.Refusal.WRITER_BUSY));
        }
        return result;
    }

    public UtteranceSegmenter segmenter() {
        return segmenter;
    }

    public void maintain(long nowMs) {
        long windowMs = policy.windowMs();
        long cutoff = nowMs - windowMs;
        List<Speaker> all = new ArrayList<>(speakers.values());
        for (Speaker speaker : all) {
            if (expired(speaker, nowMs, windowMs)) {
                synchronized (admission) {
                    if (expired(speaker, nowMs, windowMs) && speakers.remove(speaker.uuid(), speaker)) shed(speaker);
                }
                continue;
            }
            speaker.audience().evict(cutoff);
            SpeakerRing ring = speaker.ring();
            if (ring == null) continue;
            if (!wanted(speaker)) {
                shed(speaker);
                continue;
            }
            ring.evict(cutoff);
        }
        if (share.exceeded()) pool.trim();
        synchronized (admission) {
            while (share.exceeded() && pool.pinnedBytes() + share.reservedBytes() < share.limitBytes()) {
                if (!shortenAnyone()) {
                    Speaker victim = lowest(null, Collections.<UUID>emptySet(), true);
                    if (victim == null) break;
                    shed(victim);
                }
                outOfRoom();
                pool.trim();
            }
        }
    }

    public int bufferedSpeakers() {
        synchronized (admission) {
            return rings;
        }
    }

    public long usedBytes() {
        return share.usedBytes();
    }

    public long limitBytes() {
        return share.limitBytes();
    }

    public boolean ranOutOfRoomSince(long sinceMs) {
        synchronized (admission) {
            return outOfRoomAtMs >= sinceMs;
        }
    }

    @Override
    public void close() {
        detach();
        try {
            if (!writer.awaitTermination(SHUTDOWN_DEADLINE_MS, TimeUnit.MILLISECONDS)) writer.shutdownNow();
        } catch (InterruptedException e) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void detach() {
        closed = true;
        ScheduledFuture<?> task = maintenanceTask;
        if (task != null) task.cancel(false);
        maintenance.shutdownNow();
        writer.shutdown();
        for (Map.Entry<Long, CompletableFuture<VoiceCapture>> entry : new ArrayList<>(pending.entrySet())) {
            if (entry.getValue().complete(VoiceCapture.refused(VoiceCapture.Refusal.STOPPED))) pending.remove(entry.getKey());
        }
        synchronized (admission) {
            for (Speaker speaker : new ArrayList<>(speakers.values())) shed(speaker);
            speakers.clear();
            exempt.clear();
        }
        pool.trim();
    }

    private static boolean expired(Speaker speaker, long nowMs, long windowMs) {
        return speaker.departed() && nowMs - speaker.departedAtMs() > windowMs;
    }

    boolean wanted(Speaker speaker) {
        return policy.buffers(speaker.rank()) || !speaker.owedSpeech().isEmpty() || (!speaker.departed() && watchList.watches(speaker));
    }

    WatchList watchList() {
        return watchList;
    }

    Collection<Speaker> speakers() {
        return Collections.unmodifiableCollection(speakers.values());
    }

    @Nullable Speaker speaker(UUID uuid) {
        return speakers.get(uuid);
    }

    @Nullable PacketDecryptor currentDecryptor() {
        return decryptor;
    }

    Logger logger() {
        return logger;
    }

    EvidenceShare share() {
        return share;
    }

    private List<Speaker> candidates(CaptureSpec spec, Speaker target, long fromMs, long toMs) {
        List<Speaker> candidates = new ArrayList<>();
        UUID reporter = spec.getReporter();
        for (Speaker speaker : speakers.values()) {
            if (speaker == target || speaker.ring() == null || exempt.contains(speaker.uuid())) continue;
            boolean candidate;
            switch (spec.getView()) {
                case REPORTER:
                    candidate = reporter != null && (speaker.uuid().equals(reporter) || speaker.audience().anyHeardBy(reporter, fromMs, toMs));
                    break;
                case CONVERSATION:
                    candidate = speaker.audience().anyHeardBy(target.uuid(), fromMs, toMs) || target.audience().anyHeardBy(speaker.uuid(), fromMs, toMs);
                    break;
                default:
                    candidate = false;
                    break;
            }
            if (candidate) candidates.add(speaker);
        }
        return candidates;
    }

    private void write(CaptureSpec spec, CaptureMaterial material, long id, CompletableFuture<VoiceCapture> result) {
        VoiceCapture capture = VoiceCapture.refused(VoiceCapture.Refusal.WRITE_FAILED);
        try {
            capture = compose(spec, material);
        } finally {
            material.release();
            finish(id, result, capture);
        }
    }

    private VoiceCapture compose(CaptureSpec spec, CaptureMaterial material) {
        ViewSelection selection = material.select(spec);
        VoiceCapture.Refusal refusal = selection.refusal();
        if (refusal != null) return VoiceCapture.refused(refusal);
        while (true) {
            VoiceCapture capture = compose(spec, selection, material.keepOnly(selection));
            ViewSelection smaller = selection.withoutQuietestContext();
            if (capture.getRefusal() != VoiceCapture.Refusal.MEMORY_BUDGET || smaller == null) return capture;
            selection = smaller;
        }
    }

    private VoiceCapture compose(CaptureSpec spec, ViewSelection selection, Set<UUID> held) {
        if (closed) return VoiceCapture.refused(VoiceCapture.Refusal.STOPPED);
        String clipId = UUID.randomUUID().toString();
        Path file = output.directory().resolve(clipId + VoiceClipFormat.FILE_EXTENSION);
        Path partial = output.directory().resolve(clipId + VoiceClipFormat.FILE_EXTENSION + PARTIAL_EXTENSION);
        try {
            PlanOutcome outcome = composer.plan(spec, selection, decryptor);
            ClipPlan plan = outcome.plan();
            if (plan == null) return VoiceCapture.refused(outcome.refusal());
            long working = plan.archiveBytes() + COMPOSE_WORKING_BYTES;
            if (!reserveForCompose(working, held)) return VoiceCapture.refused(VoiceCapture.Refusal.MEMORY_BUDGET);
            try {
                byte[] archive = plan.write();
                VoiceClipScan.scan(archive);
                try (OutputStream out = output.create(partial)) {
                    out.write(archive);
                }
                Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE);
                return VoiceCapture.written(new CapturedVoiceClip(clipId, file, archive.length, sha256(archive), plan.manifest()));
            } finally {
                share.releaseReservation(working);
            }
        } catch (VoiceFormatException e) {
            logger.warning("[voice] Could not capture the voice of " + displayName(spec.getTarget())
                    + ": the clip would not pass the upload check: " + e.getMessage());
            discard(partial);
            return VoiceCapture.refused(VoiceCapture.Refusal.UNUPLOADABLE);
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "[voice] Could not capture the voice of " + displayName(spec.getTarget())
                    + ": the clip could not be written", e);
            discard(partial);
            discard(file);
            return VoiceCapture.refused(VoiceCapture.Refusal.WRITE_FAILED);
        } catch (Error e) {
            discard(partial);
            discard(file);
            throw e;
        }
    }

    private String displayName(UUID speaker) {
        String name = nameOf(speaker);
        return name == null ? speaker.toString() : name;
    }

    private boolean reserveForCompose(long bytes, Set<UUID> spared) {
        synchronized (admission) {
            while (!share.reserveWithinLimit(bytes)) {
                if (pool.pinnedBytes() + share.reservedBytes() + bytes > share.limitBytes()) return false;
                pool.trim();
                if (share.reserveWithinLimit(bytes)) return true;
                outOfRoom();
                if (shortenAnyone()) continue;
                Speaker victim = lowest(null, spared, true);
                if (victim == null) return false;
                shed(victim);
            }
            return true;
        }
    }

    private void finish(long id, CompletableFuture<VoiceCapture> result, VoiceCapture capture) {
        pending.remove(id);
        CapturedVoiceClip written = capture.getClip();
        if (!result.complete(capture) && written != null) discard(written.getFile());
    }

    private SpeakerRing.Append appendWhenFull(Speaker speaker, SpeakerRing ring, byte[] data, int offset, int length, int flags, long nowMs) {
        outOfRoom();
        SpeakerRing.Append appended = SpeakerRing.Append.NO_ROOM;
        while (appended == SpeakerRing.Append.NO_ROOM && shortenLongest(speaker, ring)) {
            appended = ring.append(nowMs, flags, data, offset, length);
        }
        if (appended == SpeakerRing.Append.NO_ROOM) appended = ring.appendOverOldest(nowMs, flags, data, offset, length);
        if (appended == SpeakerRing.Append.NO_ROOM && shedBelow(speaker)) appended = ring.append(nowMs, flags, data, offset, length);
        if (appended == SpeakerRing.Append.NO_ROOM) speaker.backOff(nowMs + ADMISSION_BACKOFF_MS);
        return appended;
    }

    private boolean shortenLongest(Speaker speaker, SpeakerRing ring) {
        synchronized (admission) {
            SpeakerRing longest = null;
            int slabs = ring.slabCount() + 1;
            for (Speaker candidate : speakers.values()) {
                SpeakerRing other = candidate.ring();
                if (candidate == speaker || other == null || speaker.ranksBelow(candidate)) continue;
                int held = other.slabCount();
                if (held > slabs && other.canGiveUpOldest()) {
                    longest = other;
                    slabs = held;
                }
            }
            return longest != null && longest.giveUpOldest();
        }
    }

    private boolean shortenAnyone() {
        synchronized (admission) {
            Speaker longest = null;
            int slabs = 0;
            for (Speaker candidate : speakers.values()) {
                SpeakerRing ring = candidate.ring();
                if (ring == null || !ring.canGiveUpOldest()) continue;
                if (longest != null && longest.ranksBelow(candidate)) continue;
                int held = ring.slabCount();
                if (longest == null || candidate.ranksBelow(longest) || held > slabs) {
                    longest = candidate;
                    slabs = held;
                }
            }
            SpeakerRing ring = longest == null ? null : longest.ring();
            return ring != null && ring.giveUpOldest();
        }
    }

    private @Nullable SpeakerRing admit(Speaker speaker, long nowMs) {
        synchronized (admission) {
            SpeakerRing existing = speaker.ring();
            if (existing != null) return existing;
            if (closed || speaker.departed() || exempt.contains(speaker.uuid()) || speakers.get(speaker.uuid()) != speaker) return null;
            if (!share.admits(rings + 1, Slab.BYTES) && !makeRoomFor(speaker)) {
                outOfRoom();
                speaker.backOff(nowMs + ADMISSION_BACKOFF_MS);
                return null;
            }
            SpeakerRing ring = new SpeakerRing(pool, policy.windowMs());
            speaker.ring(ring);
            rings++;
            return ring;
        }
    }

    private boolean makeRoomFor(Speaker speaker) {
        Speaker victim = lowest(speaker, Collections.<UUID>emptySet(), false);
        if (victim == null) return false;
        shed(victim);
        outOfRoom();
        return share.admits(rings + 1, Slab.BYTES);
    }

    private boolean shedBelow(Speaker speaker) {
        synchronized (admission) {
            Speaker victim = lowest(speaker, Collections.<UUID>emptySet(), true);
            if (victim == null) return false;
            shed(victim);
            return true;
        }
    }

    private @Nullable Speaker lowest(@Nullable Speaker above, Set<UUID> spared, boolean mustFree) {
        Speaker lowest = null;
        for (Speaker candidate : speakers.values()) {
            SpeakerRing ring = candidate.ring();
            if (candidate == above || ring == null || spared.contains(candidate.uuid())) continue;
            if (above != null && !candidate.ranksBelow(above)) continue;
            if (mustFree && ring.freeableBytes() + candidate.audience().chargedBytes() == 0) continue;
            if (lowest == null || candidate.shedOrder(lowest) < 0) lowest = candidate;
        }
        return lowest;
    }

    void outOfRoom() {
        synchronized (admission) {
            outOfRoomAtMs = clock.getAsLong();
        }
    }

    private void shed(Speaker speaker) {
        synchronized (admission) {
            speaker.audience().clear();
            speaker.forgetOwedSpeech();
            SpeakerRing ring = speaker.ring();
            if (ring == null) return;
            speaker.ring(null);
            rings--;
            ring.releaseAll();
        }
    }

    private CompletableFuture<VoiceCapture> refused(VoiceCapture.Refusal refusal) {
        return CompletableFuture.completedFuture(VoiceCapture.refused(refusal));
    }

    private void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException e) {
            logger.fine("[voice] Could not delete " + file + ": " + e);
        }
    }

    private static String sha256(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static ThreadFactory threads(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
