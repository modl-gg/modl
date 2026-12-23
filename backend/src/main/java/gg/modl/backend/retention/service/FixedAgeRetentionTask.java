package gg.modl.backend.retention.service;

import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.repository.AgeRetainedRecords;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;

public final class FixedAgeRetentionTask implements RetentionTask {
    private final String subject;
    private final AgeRetainedRecords records;
    private final Duration retention;
    private final TimedDrain drain;

    public FixedAgeRetentionTask(String subject, AgeRetainedRecords records, Duration retention, TimedDrain drain) {
        this.subject = subject;
        this.records = records;
        this.retention = retention;
        this.drain = drain;
    }

    @Override
    public String subject() {
        return subject;
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = now.minus(retention);
        return drain.drain(limit -> records.deleteOldestBatch(cutoff, limit));
    }
}
