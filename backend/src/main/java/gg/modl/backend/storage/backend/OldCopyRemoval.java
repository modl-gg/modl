package gg.modl.backend.storage.backend;

import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import gg.modl.backend.storage.service.StorageOwnerMarker.Verdict;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Slf4j
@Component
class OldCopyRemoval {
    static final int DELETE_BATCH = 1000;

    private static final byte[] PROBE_CONTENT = "modl old copy check".getBytes(StandardCharsets.UTF_8);
    private static final String PROBE_CONTENT_TYPE = "text/plain";

    private final StorageOwnerMarker ownerMarker;
    private final IdGenerator ids;
    private final AtomicBoolean running = new AtomicBoolean();

    OldCopyRemoval(StorageOwnerMarker ownerMarker, IdGenerator ids) {
        this.ownerMarker = ownerMarker;
        this.ids = ids;
    }

    static boolean holdsFiles(ObjectStorage storage) {
        try (Stream<ListedObject> objects = storage.list(StorageNamespace.KEY_PREFIX)) {
            return objects.anyMatch(object -> !OwnershipMarker.isMarkerKey(object.key()));
        } catch (RuntimeException e) {
            log.warn("Could not list the files of a former storage", e);
            return true;
        }
    }

    boolean isRemovingOldCopies() {
        return running.get();
    }

    boolean start() {
        return running.compareAndSet(false, true);
    }

    void finish() {
        running.set(false);
    }

    Outcome remove(StorageType kind, ObjectStorage oldCopy, StorageRoute live) {
        try {
            Verdict owner = ownerMarker.inspect(oldCopy);
            if (!owner.isOwned() && !owner.isUnclaimed()) {
                return Outcome.refused(owner.requireRefusalReason());
            }
            boolean mayBeTheBucketInUse = kind == StorageType.S3 && live.writeKind() == StorageType.S3;
            if (mayBeTheBucketInUse && sharesFilesWith(oldCopy, live.writeTarget())) {
                log.warn("An old copy is the bucket in use under another address; its entry is forgotten and no file is deleted");
                return Outcome.done(0);
            }
            return deleteEveryFile(oldCopy);
        } catch (RuntimeException e) {
            log.warn("Removing the old copies stopped", e);
            return Outcome.refused(FailureDescriptions.describe(e));
        }
    }

    private boolean sharesFilesWith(ObjectStorage oldCopy, ObjectStorage live) {
        String probe = StorageNamespace.CONNECTION_PROBE_PREFIX + ids.generateToken();
        try {
            live.write(probe, new ByteArrayInputStream(PROBE_CONTENT), PROBE_CONTENT.length, PROBE_CONTENT_TYPE);
            return oldCopy.exists(probe);
        } finally {
            deleteProbe(live, probe);
        }
    }

    private static void deleteProbe(ObjectStorage live, String probe) {
        try {
            if (!live.delete(probe)) {
                log.warn("The test file {} could not be deleted", probe);
            }
        } catch (RuntimeException e) {
            log.warn("The test file {} could not be deleted", probe, e);
        }
    }

    private static Outcome deleteEveryFile(ObjectStorage oldCopy) {
        long removed = 0;
        Set<String> attempted = new HashSet<>();
        Set<String> failed = new HashSet<>();
        List<String> batch = nextBatch(oldCopy, attempted);
        while (!batch.isEmpty()) {
            attempted.addAll(batch);
            Set<String> notDeleted = oldCopy.deleteAll(batch);
            failed.addAll(notDeleted);
            removed += batch.size() - notDeleted.size();
            batch = nextBatch(oldCopy, attempted);
        }
        return failed.isEmpty() ? Outcome.done(removed) : Outcome.refused(failed.size() + " file(s) could not be deleted");
    }

    private static List<String> nextBatch(ObjectStorage oldCopy, Set<String> skipped) {
        try (Stream<ListedObject> objects = oldCopy.list(StorageNamespace.KEY_PREFIX)) {
            return objects.map(ListedObject::key)
                .filter(key -> !OwnershipMarker.isMarkerKey(key) && !skipped.contains(key))
                .limit(DELETE_BATCH)
                .toList();
        }
    }

    record Outcome(boolean complete, long removed, @Nullable String problem) {
        static Outcome done(long removed) {
            return new Outcome(true, removed, null);
        }

        static Outcome refused(String problem) {
            return new Outcome(false, 0, problem);
        }
    }
}
