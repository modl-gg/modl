package gg.modl.backend.staff.service;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OwnerStaffRecords {
    private final StaffRepository staffRepository;
    private final StaffChanges staffChanges;
    private final Clock clock;

    public Optional<Staff> findOrCreate(Server server, String email) {
        return staffRepository.findByEmail(email).or(() -> create(server, email));
    }

    private Optional<Staff> create(Server server, String email) {
        Optional<Staff> created = Optional
            .ofNullable(SuperAdminStaffSynthesizer.synthesizeIfAdminEmail(server, email, clock.instant()))
            .map(this::store);
        created.ifPresent(owner -> staffChanges.accessChanged(server, owner.getEmail()));
        return created;
    }

    Staff store(Staff owner) {
        StaffInsertOutcome outcome = StaffUsernames.insertWithFreeUsername(staffRepository, owner, owner.getUsername(),
            UsernameHolder.OWNER);
        if (outcome != StaffInsertOutcome.INSERTED) {
            throw new ConcurrentUpdateException("The owner's staff record could not be stored: " + outcome);
        }
        return owner;
    }
}
