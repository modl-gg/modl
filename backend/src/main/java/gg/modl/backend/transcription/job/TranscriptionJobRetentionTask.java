package gg.modl.backend.transcription.job;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptionJobRetentionTask implements RetentionTask {
    static final Duration DONE_KEPT = Duration.ofDays(7);
    static final int BATCH = 500;

    private final TranscriptionJobRepository jobs;
    private final UnitOfWork unitOfWork;

    @Override
    public String subject() {
        return "finished transcription jobs";
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = now.minus(DONE_KEPT);
        long total = 0L;
        int removed;
        do {
            removed = unitOfWork.write(() -> jobs.deleteSettledBefore(TranscriptionJobStatus.DONE, cutoff, BATCH));
            total += removed;
        } while (removed == BATCH);
        return total;
    }
}
