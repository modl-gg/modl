package gg.modl.backend.audit.repository;

import gg.modl.backend.punishment.repository.PunishmentRecord;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public interface StaffActivityRepository {
    List<StaffActionSummary> summarizeLogActivityBySource(Instant startDate);

    TicketResponseCounts countTicketResponsesByStaff(Instant startDate);

    int averageResponseMinutesOf(String username, @Nullable String staffId, Instant startDate);

    List<PunishmentRecord> findPunishmentDetails(Collection<String> usernames, @Nullable String staffId, Instant startDate);

    List<StaffTicketDetail> findTicketDetails(String username, @Nullable String staffId, Instant startDate);

    Map<Instant, Long> countPunishmentsByDay(Collection<String> usernames, @Nullable String staffId, Instant startDate);

    Map<Instant, Long> countTicketResponsesByDay(String username, @Nullable String staffId, Instant startDate);

    Map<Integer, Long> countPunishmentsByType(Collection<String> usernames, @Nullable String staffId, Instant startDate);

    long countEvidenceFilesAndLinks(@Nullable String staffId, Instant startDate);
}
