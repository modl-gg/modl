package gg.modl.backend.ticket.assignment;

import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.OwnerStaffRecords;
import gg.modl.backend.staff.service.SuperAdminStaffSynthesizer;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssigneeNames {
    private static final String UNSTORED_OWNER = StaffNameKey.of(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME);

    private final StaffRepository staffRepository;
    private final OwnerStaffRecords ownerStaffRecords;
    private final Clock clock;

    public List<AssignableStaff> all(Server server) {
        List<Staff> stored = staffRepository.findAll();
        boolean ownerStored = stored.stream().anyMatch(staff -> RoleAuthorization.isSuperAdminEmail(server, staff.getEmail()));
        Stream<AssignableStaff> unstoredOwner = ownerStored || server.getAdminEmail() == null
            ? Stream.empty()
            : Stream.of(new AssignableStaff(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME, null));
        return Stream.concat(stored.stream()
                .map(staff -> new AssignableStaff(staff.getUsername(), staff.getAssignedMinecraftUuid())), unstoredOwner)
            .collect(Collectors.toMap(staff -> StaffNameKey.of(staff.name()), Function.identity(), (first, second) -> first, TreeMap::new))
            .values().stream().toList();
    }

    public Optional<String> of(Server server, String staffEmail) {
        return staffRepository.findByEmail(staffEmail)
            .or(() -> Optional.ofNullable(SuperAdminStaffSynthesizer.synthesizeIfAdminEmail(server, staffEmail, clock.instant())))
            .flatMap(AssigneeNames::nameOf);
    }

    public Optional<String> lock(Server server, String staffEmail) {
        return ownerStaffRecords.findOrCreate(server, staffEmail)
            .flatMap(staff -> staffRepository.findByIdForUpdate(staff.requireId()))
            .flatMap(AssigneeNames::nameOf);
    }

    public Set<String> lockAll(Server server, Collection<String> names) {
        if (names.contains(UNSTORED_OWNER) && !staffRepository.existsByUsername(UNSTORED_OWNER)) {
            Optional.ofNullable(server.getAdminEmail()).ifPresent(email -> ownerStaffRecords.findOrCreate(server, email));
        }
        return staffRepository.findByUsernames(names).stream()
            .map(Staff::requireId)
            .sorted()
            .map(staffRepository::findByIdForUpdate)
            .flatMap(Optional::stream)
            .map(AssigneeNames::nameOf)
            .flatMap(Optional::stream)
            .collect(Collectors.toUnmodifiableSet());
    }

    private static Optional<String> nameOf(Staff staff) {
        return Optional.ofNullable(TicketAssigneeUtil.normalizeSingle(staff.getUsername()));
    }
}
