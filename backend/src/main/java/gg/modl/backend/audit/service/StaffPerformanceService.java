package gg.modl.backend.audit.service;

import gg.modl.backend.analytics.service.ReportPeriod;
import gg.modl.backend.audit.dto.response.StaffDetailsResponse;
import gg.modl.backend.audit.dto.response.StaffPerformanceResponse;
import gg.modl.backend.audit.repository.StaffActionSummary;
import gg.modl.backend.audit.repository.StaffActivityRepository;
import gg.modl.backend.audit.repository.TicketResponseCounts;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentPhase;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.StaffIssuedPunishments;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.EffectiveStaffRoles.ResolvedRoles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StaffPerformanceService {
    private static final String DEFAULT_ROLE = "User";
    private static final String NO_SUBJECT = "No Subject";
    private static final String UNKNOWN_PLAYER = "Unknown";

    private final StaffActivityRepository staffActivityRepository;
    private final PunishmentRepository punishmentRepository;
    private final StaffRepository staffRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final StaffService staffService;
    private final EffectiveStaffRoles effectiveStaffRoles;
    private final Clock clock;

    public List<StaffPerformanceResponse> getStaffPerformance(Server server, String period) {
        Instant start = ReportPeriod.parse(period).startingBefore(clock.instant());
        List<Staff> allStaff = staffRepository.findAll();
        ResolvedRoles roles = effectiveStaffRoles.forStaff(server, allStaff);
        StaffTotals totals = new StaffTotals(
            loggedActionsByName(staffActivityRepository.summarizeLogActivityBySource(start)),
            staffActivityRepository.countTicketResponsesByStaff(start),
            StaffIssuedPunishments.of(allStaff, punishmentRepository.countByIssuer(start)));
        return allStaff.stream()
            .filter(staff -> staff.getUsername() != null)
            .map(staff -> toPerformance(staff, totals, roles))
            .sorted(Comparator.comparingInt(StaffPerformanceResponse::totalActions).reversed())
            .toList();
    }

    private static StaffPerformanceResponse toPerformance(Staff staff, StaffTotals totals, ResolvedRoles roles) {
        String name = normalized(staff.getUsername());
        long ticketActions = totals.responses().writtenBy(staff);
        long punishments = totals.punishments().issuedBy(staff);
        long actions = Math.max(totals.loggedActions().getOrDefault(name, 0), ticketActions + punishments);
        return new StaffPerformanceResponse(
            staff.requireId(),
            staff.getUsername(),
            roleNameOf(staff, roles),
            Math.toIntExact(actions),
            Math.toIntExact(ticketActions),
            Math.toIntExact(punishments));
    }

    private static String roleNameOf(Staff staff, ResolvedRoles roles) {
        String name = roles.roleName(staff);
        return name.isEmpty() ? DEFAULT_ROLE : name;
    }

    private static Map<String, Integer> loggedActionsByName(List<StaffActionSummary> summaries) {
        Map<String, Integer> actions = new HashMap<>();
        summaries.forEach(summary -> actions.merge(normalized(summary.source()), summary.total(), Integer::sum));
        return actions;
    }

    public StaffDetailsResponse getStaffDetails(Server server, String username, String period) {
        Instant now = clock.instant();
        Instant start = ReportPeriod.parse(period).startingBefore(now);
        Optional<StaffResponse> staff = staffService.getStaffByUsername(server, username);
        String staffId = staff.map(StaffResponse::id).orElse(null);
        List<String> names = new ArrayList<>(List.of(username));
        staff.map(StaffResponse::assignedMinecraftUsername)
            .filter(assigned -> !assigned.isEmpty() && !normalized(assigned).equals(normalized(username)))
            .ifPresent(names::add);

        List<StaffDetailsResponse.PunishmentDetail> punishments =
            staffActivityRepository.findPunishmentDetails(names, staffId, start).stream()
                .map(found -> toPunishmentDetail(server, found, now))
                .toList();
        List<StaffDetailsResponse.TicketDetail> tickets = staffActivityRepository.findTicketDetails(username, staffId, start).stream()
            .map(ticket -> new StaffDetailsResponse.TicketDetail(
                ticket.id(),
                Objects.requireNonNullElse(ticket.subject(), NO_SUBJECT),
                ticket.category().getId(),
                ticket.status().getId(),
                ticket.lastActivityAt(),
                responseMinutes(ticket.createdAt(), ticket.firstReplyAt())))
            .toList();
        Map<Instant, Long> responsesByDay = staffActivityRepository.countTicketResponsesByDay(username, staffId, start);
        List<StaffDetailsResponse.DailyActivity> daily = dailyActivity(
            staffActivityRepository.countPunishmentsByDay(names, staffId, start), responsesByDay);
        Map<Integer, Long> punishmentsByType = staffActivityRepository.countPunishmentsByType(names, staffId, start);
        List<StaffDetailsResponse.PunishmentTypeBreakdown> byType = punishmentsByType.entrySet().stream()
            .map(entry -> new StaffDetailsResponse.PunishmentTypeBreakdown(
                punishmentTypeService.getPunishmentTypeName(server, entry.getKey()), Math.toIntExact(entry.getValue())))
            .toList();
        int evidenceUploads = Math.toIntExact(staffActivityRepository.countEvidenceFilesAndLinks(staffId, start));
        int averageResponse = staffActivityRepository.averageResponseMinutesOf(username, staffId, start);

        return new StaffDetailsResponse(username, period, punishments, tickets, daily, byType,
            new StaffDetailsResponse.Summary(
                Math.toIntExact(total(punishmentsByType)), Math.toIntExact(total(responsesByDay)), averageResponse, evidenceUploads));
    }

    private StaffDetailsResponse.PunishmentDetail toPunishmentDetail(Server server, PunishmentRecord found, Instant now) {
        Punishment punishment = found.punishment();
        return new StaffDetailsResponse.PunishmentDetail(
            punishment.getId(),
            found.playerMinecraftUuid(),
            Objects.requireNonNullElse(found.playerUsername(), UNKNOWN_PLAYER),
            punishmentTypeService.getPunishmentTypeName(server, punishment.getTypeOrdinal()),
            punishment.data().reason(),
            punishment.data().duration(),
            punishment.getIssued(),
            PunishmentPhase.of(punishment, now),
            punishment.hasRollback(),
            punishment.enforcementCategory().displayName());
    }

    private static List<StaffDetailsResponse.DailyActivity> dailyActivity(
        Map<Instant, Long> punishments, Map<Instant, Long> responses) {
        Set<Instant> days = new TreeSet<>(punishments.keySet());
        days.addAll(responses.keySet());
        return days.stream()
            .map(day -> new StaffDetailsResponse.DailyActivity(
                LocalDate.ofInstant(day, ZoneOffset.UTC).toString(),
                Math.toIntExact(punishments.getOrDefault(day, 0L)),
                Math.toIntExact(responses.getOrDefault(day, 0L))))
            .toList();
    }

    private static long total(Map<?, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private static int responseMinutes(Instant createdAt, Instant firstReplyAt) {
        return (int) Duration.between(createdAt, firstReplyAt).toMinutes();
    }

    private static String normalized(String name) {
        return StaffNameKey.of(name);
    }

    private record StaffTotals(
        Map<String, Integer> loggedActions,
        TicketResponseCounts responses,
        StaffIssuedPunishments punishments) {
    }
}
