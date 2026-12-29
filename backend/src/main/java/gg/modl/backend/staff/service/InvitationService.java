package gg.modl.backend.staff.service;

import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.password.AccountPasswords;
import gg.modl.backend.auth.password.PreparedPassword;
import gg.modl.backend.auth.repository.StaffCredentialRepository;
import gg.modl.backend.auth.settings.SignInMethod;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.email.ValidityPeriod;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.request.InviteStaffRequest;
import gg.modl.backend.staff.dto.response.InviteResultResponse;
import gg.modl.backend.staff.repository.InvitationRepository;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class InvitationService {
    private final StaffRepository staffRepository;
    private final InvitationRepository invitationRepository;
    private final StaffService staffService;
    private final EmailService emailService;
    private final IdGenerator idGenerator;
    private final OneTimeCodeCodec oneTimeCodeCodec;
    private final PublicUrls publicUrls;
    private final EmailCapability emailCapability;
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;
    private final RankLocks rankLocks;
    private final StaffChanges staffChanges;
    private final PanelActionAuditor panelActionAuditor;
    private final StaffCredentialRepository credentialRepository;
    private final AccountPasswords accountPasswords;
    private final SignInSettingsService signInSettings;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    private static final ValidityPeriod INVITATION_VALIDITY = new ValidityPeriod(Duration.ofHours(24));
    private static final String ROLE_NO_LONGER_EXISTS =
        "This invitation references a role that no longer exists. Please request a new invitation.";
    private static final String ROLE_MUST_BE_REISSUED = "This invitation role must be reissued by an administrator";

    public InviteResultResponse sendInvitations(Server server, InviteStaffRequest request, RoleAuthorization.PerformerAuthority performer) {
        List<String> emailsToInvite = new ArrayList<>();
        if (request.emails() != null && !request.emails().isEmpty()) {
            emailsToInvite.addAll(request.emails());
        } else if (request.email() != null) {
            emailsToInvite.add(request.email());
        }

        if (emailsToInvite.isEmpty()) {
            throw new ValidationException("No emails provided");
        }
        if (emailsToInvite.size() > RequestValidationLimits.STAFF_EMAILS_MAX_ENTRIES) {
            throw new ValidationException("At most " + RequestValidationLimits.STAFF_EMAILS_MAX_ENTRIES
                + " invitations can be sent at once");
        }

        List<String> normalizedEmailsToInvite = emailsToInvite.stream()
            .map(EmailAddressUtil::normalize)
            .filter(Objects::nonNull)
            .distinct()
            .toList();

        if (normalizedEmailsToInvite.isEmpty()) {
            throw new ValidationException("No valid emails provided");
        }
        StaffRole grantedRole = roleAuthorization.assertGrantableRole(server, performer, request.role());

        List<String> success = new ArrayList<>();
        Map<String, InvitationRefusal> refusals = new LinkedHashMap<>();
        List<InviteResultResponse.InviteLink> inviteLinks = new ArrayList<>();

        try {
            for (String email : normalizedEmailsToInvite) {
                try {
                    inviteLinks.add(processInvitation(server, email, grantedRole, performer));
                    success.add(email);
                } catch (InvitationRefusedException | ForbiddenException | ValidationException refused) {
                    refusals.put(email, InvitationRefusal.of(refused));
                }
            }
        } finally {
            auditInvited(server, performer, grantedRole, success.size());
        }

        if (success.isEmpty()) {
            throw InvitationRefusal.common(refusals.values()).toException();
        }

        List<InviteResultResponse.FailedInvite> failed = refusals.entrySet().stream()
            .map(refused -> new InviteResultResponse.FailedInvite(refused.getKey(), refused.getValue().message()))
            .toList();
        return new InviteResultResponse(sentMessage(success.size(), failed.size()), success, failed,
            visibleInviteLinks(inviteLinks));
    }

    private void auditInvited(Server server, RoleAuthorization.PerformerAuthority performer, StaffRole role, int sent) {
        if (sent > 0) {
            panelActionAuditor.recordStaffAction(server, performer.email(),
                "Invited " + sent + " staff member(s) as " + role.getName());
        }
    }

    private static String sentMessage(int sent, int failed) {
        if (failed > 0) {
            return sent + " invitation(s) sent successfully, " + failed + " failed.";
        }
        return sent == 1 ? "Invitation sent successfully." : sent + " invitations sent successfully.";
    }

    private List<InviteResultResponse.InviteLink> visibleInviteLinks(List<InviteResultResponse.InviteLink> inviteLinks) {
        return emailCapability.isDeliveryEnabled() ? List.of() : List.copyOf(inviteLinks);
    }

    private InviteResultResponse.InviteLink processInvitation(Server server, String email, StaffRole role,
                                                              RoleAuthorization.PerformerAuthority performer) {
        if (!EmailAddressUtil.isValid(email)) {
            throw InvitationRefusal.INVALID_EMAIL.toException();
        }
        if (RoleAuthorization.isSuperAdminEmail(server, email)) {
            throw InvitationRefusal.OWNER_EMAIL.toException();
        }

        String invitationId = EntityIds.next();
        String token = idGenerator.generateToken();
        String tokenHash = oneTimeCodeCodec.hash(token);
        Optional<InvitationRefusal> refusal =
            unitOfWork.write(() -> storeInvitation(server, invitationId, email, role, performer, tokenHash));
        if (refusal.isPresent()) {
            throw refusal.get().toException();
        }

        String invitationLink = publicUrls.invitation(token);
        emailInvitation(server, email, role, invitationLink);
        return new InviteResultResponse.InviteLink(email, invitationLink);
    }

    private Optional<InvitationRefusal> storeInvitation(Server server, String invitationId, String email, StaffRole role,
                                                        RoleAuthorization.PerformerAuthority performer, String tokenHash) {
        rankLocks.lockStaff(server, performer);
        rankLocks.lockRoles(performer, role.getId());
        roleAuthorization.assertGrantableRoleId(server, performer, role.getId());
        if (staffRepository.existsByEmail(email)) {
            return Optional.of(InvitationRefusal.ALREADY_STAFF);
        }
        Instant now = clock.instant();
        if (invitationRepository.existsActiveByEmail(email, now)) {
            return Optional.of(InvitationRefusal.ALREADY_PENDING);
        }
        invitationRepository.insert(Invitation.builder()
            .id(invitationId)
            .email(email)
            .roleId(role.getId())
            .invitedById(staffIdOf(performer))
            .tokenHash(tokenHash)
            .expiresAt(INVITATION_VALIDITY.expiresAfter(now))
            .createdAt(now)
            .updatedAt(now)
            .build());
        staffChanges.invitationsChanged(server);
        return Optional.empty();
    }

    private @Nullable String staffIdOf(RoleAuthorization.PerformerAuthority performer) {
        return Optional.ofNullable(performer.email()).flatMap(staffRepository::findByEmail).map(Staff::getId).orElse(null);
    }

    private void emailInvitation(Server server, String email, StaffRole role, String invitationLink) {
        emailService.sendStaffInviteEmail(email, server.getServerName(), role.getName(), invitationLink, INVITATION_VALIDITY);
    }

    public Optional<InviteResultResponse> resendInvitation(Server server, String invitationId,
                                                           RoleAuthorization.PerformerAuthority performer) {
        Optional<RotatedInvitation> rotation = unitOfWork.write(() -> rotateInvitation(server, invitationId, performer));
        if (rotation.isEmpty()) {
            return Optional.empty();
        }
        RotatedInvitation rotated = rotation.get();
        Invitation previous = rotated.previous();
        String invitationLink = publicUrls.invitation(rotated.token());
        emailInvitation(server, previous.getEmail(), rotated.role(), invitationLink);
        panelActionAuditor.recordStaffAction(server, performer.email(),
            "Resent a staff invitation for the " + rotated.role().getName() + " role");

        return Optional.of(new InviteResultResponse(
            "Invitation resent successfully",
            List.of(previous.getEmail()),
            List.of(),
            visibleInviteLinks(List.of(new InviteResultResponse.InviteLink(previous.getEmail(), invitationLink)))
        ));
    }

    private Optional<RotatedInvitation> rotateInvitation(Server server, String invitationId,
                                                         RoleAuthorization.PerformerAuthority performer) {
        return invitationRepository.findById(invitationId).flatMap(invitation -> {
            rankLocks.lockStaff(server, performer);
            rankLocks.lockRoles(performer, invitation.getRoleId());
            StaffRole role = roleAuthorization.assertGrantableRoleId(server, performer, invitation.getRoleId());
            String token = idGenerator.generateToken();
            String tokenHash = oneTimeCodeCodec.hash(token);
            Instant now = clock.instant();
            boolean rotated = invitationRepository.rotateToken(invitationId, invitation.getTokenHash(), tokenHash,
                INVITATION_VALIDITY.expiresAfter(now), now, staffIdOf(performer));
            if (!rotated) {
                return Optional.empty();
            }
            staffChanges.invitationsChanged(server);
            return Optional.of(new RotatedInvitation(invitation, role, token));
        });
    }

    public InvitationPreview inspect(Server server, String token) {
        requireWellFormedToken(token);
        Invitation invitation = invitationRepository.findActiveByTokenHash(oneTimeCodeCodec.hash(token), clock.instant())
            .orElseThrow(AuthFailures::invitationInvalid);
        return new InvitationPreview(invitation.getEmail(), signInSettings.current().method());
    }

    public Staff acceptInvitation(Server server, String token, @Nullable String password, @Nullable String username) {
        requireWellFormedToken(token);
        Optional<PreparedPassword> prepared = passwordFor(server, token, password);
        String tokenHash = oneTimeCodeCodec.hash(token);
        return switch (unitOfWork.write(() -> redeem(server, tokenHash, prepared, username))) {
            case Redemption.Joined joined -> joined.staff();
            case Redemption.Refused refused -> throw refused.reason();
        };
    }

    private Optional<PreparedPassword> passwordFor(Server server, String token, @Nullable String password) {
        if (signInSettings.current().method() != SignInMethod.PASSWORD) {
            return Optional.empty();
        }
        inspect(server, token);
        return Optional.of(accountPasswords.prepareRequired(password));
    }

    private static void requireWellFormedToken(String token) {
        if (token == null || token.isBlank() || token.length() > RequestValidationLimits.STAFF_INVITATION_TOKEN_MAX_LENGTH) {
            throw AuthFailures.invitationInvalid();
        }
    }

    private Redemption redeem(Server server, String tokenHash, Optional<PreparedPassword> password, @Nullable String username) {
        Redemption redemption = invitationRepository.consumeActive(tokenHash, clock.instant())
            .map(invitation -> joinStaff(server, invitation, username))
            .orElseGet(() -> new Redemption.Refused(AuthFailures.invitationInvalid()));
        if (redemption instanceof Redemption.Joined joined) {
            password.ifPresent(prepared -> credentialRepository.replace(joined.staff().getEmail(), prepared.hash(), clock.instant()));
            panelActionAuditor.recordStaffAction(server, joined.staff().getEmail(), "Accepted a staff invitation and signed in");
        }
        return redemption;
    }

    private Redemption joinStaff(Server server, Invitation invitation, @Nullable String username) {
        String email = invitation.getEmail();
        if (RoleAuthorization.isSuperAdminEmail(server, email) || staffRepository.existsByEmail(email)) {
            return emailTaken();
        }
        try {
            requireSenderMayStillInvite(server, invitation);
        } catch (ForbiddenException refused) {
            return new Redemption.Refused(new ForbiddenException(ROLE_MUST_BE_REISSUED));
        } catch (ValidationException refused) {
            return new Redemption.Refused(refused);
        }
        return staffService.createInvitedStaff(server, email, invitation.getRoleId(), username)
            .<Redemption>map(Redemption.Joined::new)
            .orElseGet(InvitationService::emailTaken);
    }

    private void requireSenderMayStillInvite(Server server, Invitation invitation) {
        String senderId = invitation.getInvitedById();
        RoleAuthorization.PerformerAuthority sender = senderId == null
            ? RoleAuthorization.PerformerAuthority.owner(server.getAdminEmail())
            : roleAuthorization.staffPerformer(server, senderId);
        rankLocks.lockStaff(server, sender);
        rankLocks.lockRoles(sender, invitation.getRoleId());
        if (permissionService.getRoleById(server, invitation.getRoleId()).isEmpty()) {
            throw new ValidationException(ROLE_NO_LONGER_EXISTS);
        }
        roleAuthorization.requireStaffManage(server, sender, PermissionService.ADMIN_STAFF_MANAGE_MEMBERS);
        roleAuthorization.assertGrantableRoleId(server, sender, invitation.getRoleId());
    }

    private static Redemption emailTaken() {
        return new Redemption.Refused(new ConflictException(StaffService.STAFF_EMAIL_EXISTS_MESSAGE));
    }

    private sealed interface Redemption {
        record Joined(Staff staff) implements Redemption {
        }

        record Refused(RuntimeException reason) implements Redemption {
        }
    }

    private record RotatedInvitation(Invitation previous, StaffRole role, String token) {
    }
}
