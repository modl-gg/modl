package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.status.StatusContributor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadLimits;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class VoiceStoragePressure implements StatusContributor {
    static final int PAGE_SIZE = 50;
    static final int MAX_PAGES = 20;
    static final int MAX_PRUNE_ROUNDS = 3;
    static final Duration NOTICE_INTERVAL = Duration.ofHours(1);

    private final StorageLimitPolicy limits;
    private final UploadLimits uploadLimits;
    private final ConfirmedStorageTotal storageTotal;
    private final VoiceClipRepository clips;
    private final MediaDeletionService deletion;
    private final OperatorNotice notice;
    private final Clock clock;
    private final ReentrantLock pruning = new ReentrantLock();
    private final AtomicLong removedEarly = new AtomicLong();
    private final AtomicReference<@Nullable Instant> lastNotice = new AtomicReference<>();

    public VoiceStoragePressure(StorageLimitPolicy limits, UploadLimits uploadLimits, ConfirmedStorageTotal storageTotal,
                                VoiceClipRepository clips, MediaDeletionService deletion, OperatorNotice notice, Clock clock) {
        this.limits = limits;
        this.uploadLimits = uploadLimits;
        this.storageTotal = storageTotal;
        this.clips = clips;
        this.deletion = deletion;
        this.notice = notice;
        this.clock = clock;
    }

    public void reserve(Server server, String storageKey, long bytes) {
        try {
            limits.reserve(storageKey, bytes, limits.uploadDeadline());
        } catch (StorageLimitExceededException full) {
            if (full.shortageBytes().isEmpty()) {
                throw full;
            }
            pruning.lock();
            try {
                reserveByPruning(server, storageKey, bytes);
            } finally {
                pruning.unlock();
            }
        }
    }

    private void reserveByPruning(Server server, String storageKey, long bytes) {
        for (int pruned = 0;; pruned++) {
            try {
                limits.reserve(storageKey, bytes, limits.uploadDeadline());
                return;
            } catch (StorageLimitExceededException full) {
                OptionalLong shortage = full.shortageBytes();
                if (shortage.isEmpty() || pruned == MAX_PRUNE_ROUNDS || !prune(server, shortage.getAsLong())) {
                    throw full;
                }
            }
        }
    }

    boolean prune(Server server, long shortageBytes) {
        List<List<String>> chosen = oldestCovering(server, shortageBytes);
        long removed = 0L;
        for (List<String> page : chosen) {
            removed += deletion.deleteUnheld(server, MediaKind.VOICE, page);
        }
        if (removed > 0) {
            removedEarly.addAndGet(removed);
            announce();
        }
        return !chosen.isEmpty();
    }

    private List<List<String>> oldestCovering(Server server, long shortageBytes) {
        List<List<String>> pages = new ArrayList<>();
        long chosenBytes = 0L;
        MediaCursor cursor = null;
        for (int page = 0; page < MAX_PAGES && chosenBytes < shortageBytes; page++) {
            List<VoiceClip> oldest = clips.findOldestComplete(cursor, PAGE_SIZE);
            if (oldest.isEmpty()) {
                break;
            }
            VoiceClip last = oldest.getLast();
            cursor = new MediaCursor(last.createdAt(), last.id());
            Set<String> held = deletion.heldAmong(server, MediaKind.VOICE, oldest.stream().map(VoiceClip::id).toList());
            List<String> chosen = new ArrayList<>();
            for (VoiceClip clip : oldest) {
                if (chosenBytes >= shortageBytes) {
                    break;
                }
                if (!held.contains(clip.id())) {
                    chosen.add(clip.id());
                    chosenBytes += clip.fileSize();
                }
            }
            if (!chosen.isEmpty()) {
                pages.add(chosen);
            }
        }
        return chosenBytes >= shortageBytes ? pages : List.of();
    }

    private void announce() {
        Instant now = clock.instant();
        Instant previous = lastNotice.get();
        if (previous != null && previous.plus(NOTICE_INTERVAL).isAfter(now)) {
            return;
        }
        if (lastNotice.compareAndSet(previous, now)) {
            notice.publish("Voice clips are being removed early: storage is full ({} of {}).",
                ByteFormatUtil.formatCompact(storageTotal.bytes()), ByteFormatUtil.formatCompact(uploadLimits.maxStorageBytes()));
        }
    }

    @Override
    public Set<StatusItem> items() {
        return Set.of(StatusItem.VOICE_STORAGE);
    }

    @Override
    public List<StatusFact> facts() {
        long removed = removedEarly.get();
        return List.of(removed == 0 ? StatusItem.VOICE_STORAGE.ok("none")
            : StatusItem.VOICE_STORAGE.warning(removed + " since start"));
    }
}
