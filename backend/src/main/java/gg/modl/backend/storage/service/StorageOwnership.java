package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.storage.StorageWriteTarget;
import gg.modl.backend.storage.service.StorageOwnerMarker.Verdict;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class StorageOwnership {
    static final String REFUSED_NOTICE = "This modl installation cannot use the storage for uploaded files: {}.";

    private final StorageWriteTarget storage;
    private final StorageOwnerMarker marker;
    private final OperatorNotice notice;
    private final Executor executor;
    private final AtomicReference<Optional<String>> refusal = new AtomicReference<>(Optional.empty());

    @Autowired
    public StorageOwnership(StorageWriteTarget storage, StorageOwnerMarker marker, OperatorNotice notice) {
        this(storage, marker, notice, task -> Thread.ofVirtual().name("modl-storage-owner").start(task));
    }

    StorageOwnership(StorageWriteTarget storage, StorageOwnerMarker marker, OperatorNotice notice, Executor executor) {
        this.storage = storage;
        this.marker = marker;
        this.notice = notice;
        this.executor = executor;
    }

    @EventListener(InstanceCommittedEvent.class)
    public void claimAfterCommit() {
        executor.execute(this::claim);
    }

    private void claim() {
        try {
            verify();
        } catch (RuntimeException e) {
            log.warn("Could not mark the storage as owned by this modl installation", e);
        }
    }

    public Verdict verify() {
        Verdict verdict = marker.claim(storage.writeTarget());
        record(verdict);
        return verdict;
    }

    public Optional<String> refusal() {
        return refusal.get();
    }

    private void record(Verdict verdict) {
        Optional<String> reason = Optional.ofNullable(verdict.refusalReason());
        Optional<String> previous = refusal.getAndSet(reason);
        if (reason.isPresent() && !reason.equals(previous)) {
            notice.publish(REFUSED_NOTICE, reason.get());
        }
    }
}
