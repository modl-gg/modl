package gg.modl.backend.staff.service;

import gg.modl.backend.auth.LoginLinkRevocation;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.MinecraftAssignment;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MinecraftAccountAssignments {
    private final StaffRepository staffRepository;
    private final OwnerStaffRecords ownerStaffRecords;
    private final LoginLinkRevocation loginLinkRevocation;
    private final StaffChanges staffChanges;
    private final PanelActionAuditor panelActionAuditor;
    private final Clock clock;

    public void clear(Server server, String email, @Nullable String actorEmail) {
        staffRepository.findByEmail(email)
            .flatMap(found -> staffRepository.findByIdForUpdate(found.requireId()))
            .ifPresent(staff -> store(server, staff, MinecraftAssignment.none(), actorEmail));
    }

    Optional<Staff> store(Server server, Staff staff, MinecraftAssignment requested, @Nullable String actorEmail) {
        boolean accountChanged = !Objects.equals(staff.getAssignedMinecraftUuid(), requested.uuid());
        MinecraftAssignment assignment = accountChanged ? requested : keepingConfirmation(requested, staff);
        Optional<Staff> saved = staff.getId() == null
            ? Optional.of(storeOwner(staff, assignment))
            : update(staff.getId(), assignment);
        saved.ifPresent(stored -> {
            if (accountChanged) {
                endAccessThroughPreviousAccount(stored);
                audit(server, actorEmail, describe(stored, assignment.uuid()));
            }
            staffChanges.accessChanged(server, stored.getEmail());
        });
        return saved;
    }

    private static MinecraftAssignment keepingConfirmation(MinecraftAssignment requested, Staff staff) {
        return new MinecraftAssignment(requested.uuid(), requested.username(),
            requested.confirmed() || staff.isMinecraftLinkConfirmed());
    }

    private void endAccessThroughPreviousAccount(Staff staff) {
        staffRepository.clearTwoFactor(staff.requireId());
        loginLinkRevocation.revoke(staff.getEmail());
    }

    private void audit(Server server, @Nullable String actorEmail, String description) {
        panelActionAuditor.recordStaffAction(server, actorEmail, description);
    }

    private static String describe(Staff staff, @Nullable String minecraftUuid) {
        String name = AuditActor.named(staff.getUsername()).displayName();
        return minecraftUuid == null
            ? "Removed the Minecraft account of " + name
            : "Assigned Minecraft account " + minecraftUuid + " to " + name;
    }

    private Optional<Staff> update(String staffId, MinecraftAssignment assignment) {
        return staffRepository.updateMinecraftAssignment(staffId, assignment, clock.instant())
            ? staffRepository.findById(staffId)
            : Optional.empty();
    }

    private Staff storeOwner(Staff owner, MinecraftAssignment assignment) {
        owner.setAssignedMinecraftUuid(assignment.uuid());
        owner.setAssignedMinecraftUsername(assignment.username());
        owner.setMinecraftLinkConfirmed(assignment.confirmed());
        return ownerStaffRecords.store(owner);
    }
}
