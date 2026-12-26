package gg.modl.backend.retention.service;

import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.repository.AgeRetainedRecords;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;

public final class AgeRetentionTask implements RetentionTask {
    private final String subject;
    private final AgeRetainedRecords records;
    private final Function<Server, Duration> age;
    private final TimedDrain drain;

    public AgeRetentionTask(String subject, AgeRetainedRecords records, Function<Server, Duration> age, TimedDrain drain) {
        this.subject = subject;
        this.records = records;
        this.age = age;
        this.drain = drain;
    }

    @Override
    public String subject() {
        return subject;
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = now.minus(age.apply(server));
        return drain.drain(limit -> records.deleteOldestBatch(cutoff, limit));
    }
}
