package gg.modl.backend.staff.service;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.database.ConcurrentUpdateException;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.EffectiveStaffRoles.ResolvedRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.repository.InvitationRepository;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StaffService {
    public static final String STAFF_EMAIL_EXISTS_MESSAGE = "A staff member with this email already exists.";
    private static final String USERNAME_UNAVAILABLE_MESSAGE =
        "Could not reserve a username for the new staff member. Please try again.";

    private final InvitationRepository invitationRepository;
    private final StaffRepository staffRepository;
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;
    private final EffectiveStaffRoles effectiveStaffRoles;
    private final RankLocks rankLocks;
    private final AccountOffboarding accountOffboarding;
    private final GeneralSettingsService generalSettingsService;
    private final TicketRepository ticketRepository;
    private final TicketPanelInvalidation ticketPanelInvalidation;
    private final StaffChanges staffChanges;
    private final PanelActionAuditor panelActionAuditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public List<StaffResponse> getAllStaff(Server server) {
        return unitOfWork.read(() -> loadListing(server).responses(staff -> List.of(), invitation -> List.of()));
    }

    public StaffDirectory getStaffForPanel(Server server, RoleAuthorization.PerformerAuthority performer) {
        return unitOfWork.read(() -> {
            StaffMemberActions actions = new StaffMemberActions(roleAuthorization.rightsOf(server, performer));
            return new StaffDirectory(loadListing(server).responses(actions::on, actions::on), actions.grantableRoles());
        });
    }

    private Listing loadListing(Server server) {
        Instant now = clock.instant();
        List<Staff> members = withOwner(server, staffRepository.findAll(), now);
        List<Invitation> invitations = invitationRepository.findActive(now);
        return new Listing(members, effectiveStaffRoles.forStaff(server, members), invitations,
            permissionService.resolveRoleNames(server, invitations.stream().map(Invitation::getRoleId).toList()));
    }

    private static List<Staff> withOwner(Server server, List<Staff> stored, Instant now) {
        String ownerEmail = server.getAdminEmail();
        boolean ownerStored = stored.stream().anyMatch(staff -> RoleAuthorization.isSuperAdminEmail(server, staff.getEmail()));
        if (ownerStored || ownerEmail == null) {
            return stored;
        }
        List<Staff> members = new ArrayList<>(stored.size() + 1);
        members.add(SuperAdminStaffSynthesizer.synthesizeFor(server, ownerEmail, now));
        members.addAll(stored);
        return members;
    }

    private record Listing(List<Staff> members, ResolvedRoles memberRoles, List<Invitation> invitations,
                           Map<String, String> invitedRoleNames) {
        List<StaffResponse> responses(Function<Staff, List<StaffResponse.Action>> actionsOnMember,
                                      Function<Invitation, List<StaffResponse.Action>> actionsOnInvitation) {
            return Stream.concat(
                members.stream().map(staff ->
                    StaffResponseFactory.active(staff, memberRoles.roleName(staff), actionsOnMember.apply(staff))),
                invitations.stream().map(invitation -> StaffResponseFactory.invited(invitation,
                    invitedRoleNames.getOrDefault(invitation.getRoleId(), invitation.getRoleId()),
                    actionsOnInvitation.apply(invitation)))
            ).toList();
        }
    }

    private StaffResponse toStaffResponse(Server server, Staff staff) {
        return StaffResponseFactory.active(staff, permissionService.effectiveRoleName(server, staff));
    }

    private @Nullable String roleIdNamed(Server server, String roleName) {
        return permissionService.getRoleByName(server, roleName).map(StaffRole::getId).orElse(null);
    }

    public Optional<StaffResponse> getStaffByUsername(Server server, String username) {
        return staffRepository.findByUsername(username).map(staff -> toStaffResponse(server, staff));
    }

    public Optional<Staff> createInvitedStaff(Server server, String email, String roleId, @Nullable String chosenUsername) {
        return unitOfWork.write(() -> {
            Optional<Staff> created = chosenUsername == null
                ? insertWithNeutralUsername(newStaff(server, email, StaffUsernames.NEUTRAL, roleId))
                : insertWithChosenUsername(newStaff(server, email, StaffUsernames.normalized(chosenUsername), roleId));
            created.ifPresent(staff -> staffChanges.accessChanged(server, email));
            return created;
        });
    }

    private Optional<Staff> insertWithNeutralUsername(Staff staff) {
        return switch (StaffUsernames.insertWithFreeUsername(staffRepository, staff, StaffUsernames.NEUTRAL, UsernameHolder.STAFF)) {
            case INSERTED -> Optional.of(staff);
            case EMAIL_TAKEN -> Optional.empty();
            case USERNAME_TAKEN, CONFLICT -> throw new ServiceUnavailableException(USERNAME_UNAVAILABLE_MESSAGE);
        };
    }

    private Optional<Staff> insertWithChosenUsername(Staff staff) {
        StaffUsernames.requireUnreserved(staff.getUsername(), UsernameHolder.STAFF);
        return switch (staffRepository.insert(staff)) {
            case INSERTED -> Optional.of(staff);
            case EMAIL_TAKEN -> Optional.empty();
            case USERNAME_TAKEN -> throw StaffUsernames.taken();
            case CONFLICT -> throw new ServiceUnavailableException(USERNAME_UNAVAILABLE_MESSAGE);
        };
    }

    private Staff newStaff(Server server, String email, String username, String roleId) {
        Instant now = clock.instant();
        return Staff.builder()
            .email(email)
            .username(username)
            .roleId(roleId)
            .language(generalSettingsService.getGeneralSettings(server).getDefaultLanguage())
            .createdAt(now)
            .updatedAt(now)
            .build();
    }

    public boolean deleteStaff(Server server, String id, RoleAuthorization.PerformerAuthority performer) {
        return unitOfWork.write(() -> {
            Optional<Invitation> pendingInvitation = invitationRepository.findById(id);
            if (pendingInvitation.isPresent()) {
                return revokeInvitation(server, pendingInvitation.get(), performer);
            }
            return staffRepository.findById(id)
                .map(staff -> removeStaffMember(server, staff, performer))
                .orElse(false);
        });
    }

    private boolean revokeInvitation(Server server, Invitation invitation, RoleAuthorization.PerformerAuthority performer) {
        rankLocks.lockStaff(server, performer);
        rankLocks.lockRoles(performer, invitation.getRoleId());
        roleAuthorization.assertCanRevokeInvitation(server, performer, invitation.getRoleId());
        if (!invitationRepository.deleteById(invitation.getId())) {
            return false;
        }
        staffChanges.invitationsChanged(server);
        audit(server, performer, "Revoked a staff invitation for the "
            + permissionService.resolveRoleName(server, invitation.getRoleId()) + " role");
        return true;
    }

    private boolean removeStaffMember(Server server, Staff found, RoleAuthorization.PerformerAuthority performer) {
        releaseTickets(server, found);
        rankLocks.lockStaff(server, performer, found.requireId());
        Staff staffToRemove = staffRepository.findByIdForUpdate(found.requireId()).orElse(null);
        if (staffToRemove == null) {
            return false;
        }
        requireSameName(found, staffToRemove);
        rankLocks.lockRoles(performer, staffToRemove.getRoleId());
        roleAuthorization.assertCanActOnStaff(server, performer, staffToRemove);
        if (!staffRepository.deleteById(staffToRemove.requireId())) {
            return false;
        }
        accountOffboarding.revokeAllAccess(server, staffToRemove.getEmail());
        staffChanges.accessChanged(server, staffToRemove.getEmail());
        audit(server, performer, "Removed staff member " + nameOf(staffToRemove));
        return true;
    }

    private static void requireSameName(Staff found, Staff locked) {
        if (!StaffNameKey.of(found.getUsername()).equals(StaffNameKey.of(locked.getUsername()))) {
            throw new ConcurrentUpdateException("The staff member was renamed while they were removed");
        }
    }

    private void releaseTickets(Server server, Staff staff) {
        ticketRepository.releaseAssignee(StaffNameKey.of(staff.getUsername()));
        ticketPanelInvalidation.afterCommit(server);
    }

    public Optional<StaffResponse> updateStaffRole(Server server, String id, String newRole, RoleAuthorization.PerformerAuthority performer) {
        Optional<Staff> updated = unitOfWork.write(() -> {
            rankLocks.lockStaff(server, performer, id);
            return staffRepository.findByIdForUpdate(id).flatMap(staff -> changeRole(server, staff, newRole, performer));
        });
        return updated.map(staff -> toStaffResponse(server, staff));
    }

    private Optional<Staff> changeRole(Server server, Staff staff, String newRole, RoleAuthorization.PerformerAuthority performer) {
        String grantedRoleId = roleIdNamed(server, newRole);
        rankLocks.lockRoles(performer, staff.getRoleId(), grantedRoleId);
        roleAuthorization.assertCanActOnStaff(server, performer, staff);
        StaffRole grantedRole = roleAuthorization.assertGrantableRoleId(server, performer, grantedRoleId);
        String previousRoleName = permissionService.resolveRoleName(server, staff.getRoleId());
        String staffId = staff.requireId();
        if (!staffRepository.updateRole(staffId, grantedRole.getId(), clock.instant())) {
            return Optional.empty();
        }
        Optional<Staff> stored = staffRepository.findById(staffId);
        stored.ifPresent(changed -> staffChanges.accessChanged(server, changed.getEmail()));
        if (stored.isPresent() && !grantedRole.getId().equals(staff.getRoleId())) {
            audit(server, performer, "Changed the role of " + nameOf(staff) + " from " + previousRoleName
                + " to " + grantedRole.getName());
        }
        return stored;
    }

    private void audit(Server server, RoleAuthorization.PerformerAuthority performer, String description) {
        panelActionAuditor.recordStaffAction(server, performer.email(), description);
    }

    private static String nameOf(Staff staff) {
        return AuditActor.named(staff.getUsername()).displayName();
    }

    public void offboardPreviousAdminEmail(Server server, @Nullable String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        unitOfWork.write(() -> {
            Optional<Staff> previousOwner = staffRepository.findByEmail(email);
            boolean remainsStaff = previousOwner
                .filter(staff -> !RoleAuthorization.SUPER_ADMIN_ROLE_ID.equals(staff.getRoleId()))
                .isPresent();
            if (remainsStaff) {
                accountOffboarding.endSessions(server, email);
            } else {
                previousOwner.ifPresent(ownerRecord -> {
                    releaseTickets(server, ownerRecord);
                    staffRepository.deleteById(ownerRecord.requireId());
                });
                accountOffboarding.revokeAllAccess(server, email);
            }
            staffChanges.accessChanged(server, email);
        });
    }
}
