package gg.modl.backend.staff.service;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UnicodeAssigneeKeys {
    private final StaffRepository staffRepository;
    private final TicketRepository ticketRepository;
    private final TicketPanelInvalidation ticketPanelInvalidation;
    private final InstanceContext instanceContext;
    private final ScheduledDatabaseJobs databaseJobs;
    private final UnitOfWork unitOfWork;

    @EventListener(InstanceCommittedEvent.class)
    public void replaceAfterCommit() {
        databaseJobs.run("Matching ticket assignees with accented staff names", () -> replace(instanceContext.instance()));
    }

    void replace(Server server) {
        if (unitOfWork.read(this::assignedStaffByUnicodeKey).isEmpty()) {
            return;
        }
        unitOfWork.write(() -> {
            Map<String, Staff> assigned = assignedStaffByUnicodeKey();
            ticketRepository.renameAssignees(assigned.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> keyOf(entry.getValue()))));
            assigned.values().stream().sorted(Comparator.comparing(Staff::requireId)).forEach(this::requireSameName);
            ticketPanelInvalidation.afterCommit(server);
        });
    }

    private Map<String, Staff> assignedStaffByUnicodeKey() {
        List<Staff> everyone = staffRepository.findAll();
        Set<String> currentKeys = everyone.stream().map(UnicodeAssigneeKeys::keyOf).collect(Collectors.toUnmodifiableSet());
        Map<String, List<Staff>> byUnicodeKey = everyone.stream().collect(Collectors.groupingBy(UnicodeAssigneeKeys::unicodeKeyOf));
        return byUnicodeKey.entrySet().stream()
            .filter(entry -> entry.getValue().size() == 1 && !currentKeys.contains(entry.getKey()))
            .filter(entry -> ticketRepository.isAssignee(entry.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().getFirst()));
    }

    private void requireSameName(Staff renamed) {
        boolean unchanged = staffRepository.findByIdForUpdate(renamed.requireId())
            .filter(locked -> keyOf(locked).equals(keyOf(renamed)))
            .isPresent();
        if (!unchanged) {
            throw new ConcurrentUpdateException("The staff member was renamed while their tickets changed");
        }
    }

    private static String keyOf(Staff staff) {
        return StaffNameKey.of(staff.getUsername());
    }

    private static String unicodeKeyOf(Staff staff) {
        return staff.getUsername().trim().toLowerCase(Locale.ROOT);
    }
}
