package gg.modl.backend.imports.service;

import gg.modl.backend.imports.data.MigrationStatus;
import java.time.Instant;
import java.util.Optional;

public record ImportOverview(
    Optional<MigrationStatus> job,
    boolean setupReady,
    long maxUploadBytes,
    int ipHistoryDays,
    Optional<Instant> ipHistoryKeptBefore
) {
}
