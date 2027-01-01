package gg.modl.backend.staff.service;

import static gg.modl.backend.database.jooq.Tables.TICKET_ASSIGNEES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.auth.CredentialServices;
import gg.modl.backend.auth.LoginLinkRevocation;
import gg.modl.backend.auth.link.PanelLoginToken;
import gg.modl.backend.auth.password.AccountPasswords;
import gg.modl.backend.auth.password.PasswordHasher;
import gg.modl.backend.auth.repository.AuthRepositories;
import gg.modl.backend.auth.repository.PanelSession;
import gg.modl.backend.auth.repository.StaffCredentialRepository;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.settings.SignInMethod;
import gg.modl.backend.auth.settings.SignInSettings;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.auth.settings.SignInSettingsStub;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.email.ValidityPeriod;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerService;
import gg.modl.backend.punishment.enforcement.MuteRuleChangePublisher;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeCatalog;
import gg.modl.backend.punishment.type.PunishmentTypeEditor;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.data.Permission;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.dto.request.ReorderRolesRequest;
import gg.modl.backend.role.dto.request.RoleRequest;
import gg.modl.backend.role.dto.response.RoleResponse;
import gg.modl.backend.role.repository.JooqStaffRoleRepository;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RoleAuthorization.PerformerAuthority;
import gg.modl.backend.role.service.RoleErrors;
import gg.modl.backend.role.service.RoleService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.repository.JooqSettingsRepository;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.request.AssignMinecraftPlayerRequest;
import gg.modl.backend.staff.dto.request.InviteStaffRequest;
import gg.modl.backend.staff.dto.response.InviteResultResponse;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.repository.JooqInvitationRepository;
import gg.modl.backend.staff.repository.JooqStaffRepository;
import gg.modl.backend.staff.repository.StaffPorts;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.support.PunishmentTypeSamples;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.assignment.AssigneeNames;
import gg.modl.backend.ticket.assignment.TicketAssignmentService;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.jooq.DSLContext;
import org.jooq.ExecuteListener;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

class StaffAccessUnitsContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String OWNER_EMAIL = "owner@example.com";
    private static final String EMAIL = "helper@example.com";
    private static final String TOKEN = "invitation-token-0123456789";
    private static final String MINECRAFT_UUID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private static final String OTHER_MINECRAFT_UUID = "11111111-2222-3333-4444-555555555555";
    private static final String MUST_BE_REISSUED = "This invitation role must be reissued by an administrator";
    private static final int CALLERS = 8;
    private static final PerformerAuthority OWNER = new PerformerAuthority(OWNER_EMAIL, null, true, true);
    private static final PerformerAuthority ADMIN = new PerformerAuthority("admin@example.com", "admin", false, true);

    @TempDir
    Path dataDirectory;

    private final Server server = TestServers.server("Test", OWNER_EMAIL);

    @SqlContractTest
    void acceptingConsumesTheInvitationAndCreatesOneStaffRow(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite(EMAIL, "helper");

            Staff joined = access.invitationService.acceptInvitation(server, TOKEN, null, " Nova ");

            assertThat(access.ports.staff().findByEmail(EMAIL)).contains(joined);
            assertThat(joined.getUsername()).isEqualTo("Nova");
            assertThat(joined.getRoleId()).isEqualTo("helper");
            assertThat(joined.getLanguage()).isEqualTo("de");
            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            assertThat(access.ports.staff().findAll()).hasSize(1);
            verify(access.cache, times(1)).evict(server, EMAIL);
            access.verifyStaffPanelsRefreshed(1);
            assertThat(access.audits.entries())
                .containsExactly(new CommittedAudits.Entry(EMAIL, "Accepted a staff invitation and signed in"));
        }
    }

    @SqlContractTest
    void simultaneousAcceptsCreateOneStaffMember(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.invite(EMAIL, "helper");

            List<Boolean> accepted = StaffPorts.simultaneously(CALLERS, caller -> {
                try {
                    access.invitationService.acceptInvitation(server, TOKEN, null, null);
                    return true;
                } catch (ValidationException alreadyUsed) {
                    return false;
                }
            });

            assertThat(accepted).containsOnlyOnce(true);
            assertThat(access.ports.staff().findAll()).hasSize(1);
        }
    }

    @SqlContractTest
    void aFailedAcceptLeavesTheInvitationRedeemable(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite(EMAIL, "helper");
            when(access.generalSettings.getGeneralSettings(server)).thenThrow(new IllegalStateException("settings unavailable"));

            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, null, null)).isInstanceOf(IllegalStateException.class);

            assertThat(access.ports.invitations().findActive(NOW)).hasSize(1);
            assertThat(access.ports.staff().findAll()).isEmpty();
            verify(access.cache, never()).evict(any(), anyString());
        }
    }

    @SqlContractTest
    void acceptingForAnExistingStaffMemberSpendsTheInvitation(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite(EMAIL, "helper");
            access.ports.staff().insert(StaffPorts.member(EMAIL, "existing"));

            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, null, null)).isInstanceOf(ConflictException.class);

            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            assertThat(access.ports.staff().findAll()).hasSize(1);
        }
    }

    @SqlContractTest
    void anInvitationNeverSignsInAsTheOwner(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite(OWNER_EMAIL, "helper");

            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, null, null)).isInstanceOf(ConflictException.class);

            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            assertThat(access.ports.staff().findAll()).isEmpty();
        }
    }

    @SqlContractTest
    void anInvitationForADeletedOrSuperAdminRoleIsSpentWithoutAStaffRow(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite(EMAIL, "deleted");
            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, null, null)).isInstanceOf(ValidationException.class);

            access.invite(EMAIL, "super-admin");
            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, null, null)).isInstanceOf(ForbiddenException.class);

            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            assertThat(access.ports.staff().findAll()).isEmpty();
        }
    }

    @SqlContractTest
    void anInviteeWithoutAChosenNameGetsANeutralOneThatSaysNothingAboutTheAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invite("jane.doe@example.com", "helper");
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, null).getUsername()).isEqualTo("Staff");

            access.invite(EMAIL, "helper");
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, null).getUsername()).isEqualTo("Staff_2");
        }
    }

    @SqlContractTest
    void aRefusedNameLeavesTheInvitationUsable(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.ports.staff().insert(StaffPorts.member("other@example.com", "Nova"));
            access.invite(EMAIL, "helper");

            assertThat(access.refusedName("nOVA")).isEqualTo(StaffUsernames.TAKEN_CODE);
            assertThat(access.refusedName("Admin")).isEqualTo(ReservedStaffNames.RESERVED_CODE);
            assertThat(access.refusedName("console")).isEqualTo(ReservedStaffNames.RESERVED_CODE);
            assertThat(access.refusedName("bo\u200Bb")).isEqualTo(StaffUsernames.INVALID_CODE);
            assertThat(access.refusedName("  ")).isEqualTo(StaffUsernames.INVALID_CODE);
            assertThat(access.refusedName("\u0410dmin")).isEqualTo(StaffUsernames.INVALID_CODE);

            assertThat(access.ports.staff().findByEmail(EMAIL)).isEmpty();
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, "Nova Two").getUsername()).isEqualTo("Nova Two");
        }
    }

    @SqlContractTest
    void aRestoredNameAvoidsCollisionsWithinTheColumnLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.ports.staff().insert(StaffPorts.member("other@example.com", "a".repeat(64)));
            Staff sameName = StaffPorts.member(EMAIL, "a".repeat(64));
            Staff unusableName = StaffPorts.member("jane.doe@example.com", " ");

            access.importedAccounts.insertRestored(sameName);
            access.importedAccounts.insertRestored(unusableName);

            assertThat(access.ports.staff().findByEmail(EMAIL)).get().extracting(Staff::getUsername).isEqualTo("a".repeat(62) + "_2");
            assertThat(access.ports.staff().findByEmail("jane.doe@example.com")).get()
                .extracting(Staff::getUsername).isEqualTo("Staff");
        }
    }

    @SqlContractTest
    void anInvitationIsGoodOnlyWhileItsSenderMayStillSendIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            Staff admin = access.admin();
            Staff helper = StaffPorts.member("trainee@example.com", "trainee");
            access.ports.staff().insert(helper);

            access.inviteFrom(admin.getId(), "first@example.com", "moderator");
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, "First").getRoleId()).isEqualTo("moderator");

            access.inviteFrom("removed-sender", EMAIL, "helper");
            assertThat(access.refusedInvitation()).isEqualTo(MUST_BE_REISSUED);
            access.inviteFrom(helper.getId(), EMAIL, "helper");
            assertThat(access.refusedInvitation()).isEqualTo(MUST_BE_REISSUED);

            access.setPermissions("admin", PermissionService.ADMIN_STAFF_MANAGE_MEMBERS);
            access.inviteFrom(admin.getId(), EMAIL, "helper");
            assertThat(access.refusedInvitation()).isEqualTo(MUST_BE_REISSUED);
            access.setPermissions("helper");
            access.setPermissions("admin", PermissionService.ADMIN_STAFF_MANAGE_ROLES);
            access.inviteFrom(admin.getId(), EMAIL, "helper");
            assertThat(access.refusedInvitation()).isEqualTo(MUST_BE_REISSUED);

            assertThat(access.ports.staff().findByEmail(EMAIL)).isEmpty();
            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void theOwnerCanInviteWithAndWithoutAStaffRecordAndTakeOverAnInvitation(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.invitationService.sendInvitations(server, new InviteStaffRequest("first@example.com", null, "Admin"), OWNER);
            assertThat(access.ports.invitations().findActive(NOW)).singleElement().extracting(Invitation::getInvitedById).isNull();
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, "First").getRoleId()).isEqualTo("admin");

            Staff owner = StaffPorts.member(OWNER_EMAIL, "TheOwner");
            access.ports.staff().insert(owner);
            Invitation orphaned = access.inviteFrom("removed-sender", EMAIL, "helper");
            assertThat(access.invitationService.resendInvitation(server, orphaned.getId(), OWNER)).isPresent();
            assertThat(access.ports.invitations().findById(orphaned.getId())).get()
                .extracting(Invitation::getInvitedById).isEqualTo(owner.getId());
            assertThat(access.invitationService.acceptInvitation(server, TOKEN, null, "Second").getRoleId()).isEqualTo("helper");
        }
    }

    @SqlContractTest
    void anInvitationNamesTheStaffMemberWhoSentIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            Staff admin = access.admin();

            access.invitationService.sendInvitations(server, new InviteStaffRequest(EMAIL, null, "Helper"), ADMIN);

            assertThat(access.ports.invitations().findActive(NOW)).singleElement()
                .extracting(Invitation::getInvitedById).isEqualTo(admin.getId());
        }
    }

    @SqlContractTest
    void aPasswordInvitationStoresThePasswordTheMemberAndNothingTwice(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = passwordFixture(database);
            access.invite(EMAIL, "helper");

            Staff joined = access.invitationService.acceptInvitation(server, TOKEN, "correct horse battery", "Nova");

            assertThat(access.ports.staff().findAll()).containsExactly(joined);
            assertThat(access.passwords.findPasswordHash(EMAIL)).contains(CredentialServices.HASH_PREFIX + "correct horse battery");
            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void anUnusablePasswordKeepsTheInvitationAndStoresNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = passwordFixture(database);
            access.invite(EMAIL, "helper");

            for (String unusable : Arrays.asList(null, "", "too short")) {
                assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, TOKEN, unusable, "Nova"))
                    .as("password %s", unusable).isInstanceOf(ValidationException.class);
            }

            assertThat(access.ports.invitations().findActive(NOW)).hasSize(1);
            assertThat(access.ports.staff().findAll()).isEmpty();
            assertThat(access.passwords.findEmails()).isEmpty();
        }
    }

    @SqlContractTest
    void anUnknownInvitationIsRefusedBeforeThePasswordIsHashed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = passwordFixture(database);

            assertThatThrownBy(() -> access.invitationService.acceptInvitation(server, "another-token", "correct horse battery", "Nova"))
                .isInstanceOf(ValidationException.class);

            verify(access.passwordHasher, never()).hash(anyString());
        }
    }

    @SqlContractTest
    void sendingStoresOnlyAHashAndRefusesASecondPendingInvitation(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            InviteStaffRequest request = new InviteStaffRequest(EMAIL, null, "Helper");

            InviteResultResponse first = access.invitationService.sendInvitations(server, request, OWNER);

            assertThat(first.success()).containsExactly(EMAIL);
            access.verifyStaffPanelsRefreshed(1);
            assertThat(refusalOf(() -> access.invitationService.sendInvitations(server, request, OWNER)))
                .isEqualTo(InvitationRefusal.ALREADY_PENDING);
            access.verifyStaffPanelsRefreshed(1);
            assertThat(access.ports.invitations().findActive(NOW)).singleElement().satisfies(stored -> {
                assertThat(stored.getTokenHash()).isEqualTo(access.codec.hash(TOKEN)).isNotEqualTo(TOKEN);
                assertThat(stored.getExpiresAt()).isEqualTo(NOW.plusSeconds(86_400));
            });
        }
    }

    @SqlContractTest
    void eachInvitedAddressIsValidatedOnItsOwn(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            String growsPastTheColumn = "\u0130".repeat(127) + "@example.com";
            InviteStaffRequest request = new InviteStaffRequest(null,
                List.of("  Helper@Example.com ", "not an address", "a".repeat(250) + "@example.com", growsPastTheColumn), "Helper");

            InviteResultResponse result = access.invitationService.sendInvitations(server, request, OWNER);

            assertThat(result.success()).containsExactly(EMAIL);
            assertThat(result.failed()).hasSize(3).extracting(InviteResultResponse.FailedInvite::reason)
                .containsOnly("A valid email address is required.");
            assertThat(access.ports.invitations().findActive(NOW)).extracting(Invitation::getEmail).containsExactly(EMAIL);
        }
    }

    @SqlContractTest
    void aRequestWithoutAnyValidAddressIsRefusedWithTheInvalidEmailCode(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            InviteStaffRequest request = new InviteStaffRequest(null, List.of("not-an-email", "also not one"), "Helper");

            assertThatThrownBy(() -> access.invitationService.sendInvitations(server, request, OWNER))
                .isInstanceOfSatisfying(InvitationRefusedException.class, refused -> {
                    assertThat(refused.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(refused.getMachineCode()).isEqualTo("STAFF_INVITE_EMAIL_INVALID");
                    assertThat(refused.userMessage()).isEqualTo("A valid email address is required.");
                });
            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            verify(access.emailService, never()).sendStaffInviteEmail(anyString(), any(), anyString(), any(), any(ValidityPeriod.class));
        }
    }

    @SqlContractTest
    void oneRequestCannotInviteMoreThanTheListLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            List<String> addresses = IntStream.range(0, 51).mapToObj(index -> "staff" + index + "@example.com").toList();

            assertThatThrownBy(() -> access.invitationService.sendInvitations(server, new InviteStaffRequest(null, addresses, "Helper"), OWNER))
                .isInstanceOf(ValidationException.class);

            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
            verify(access.emailService, never()).sendStaffInviteEmail(anyString(), any(), anyString(), any(), any(ValidityPeriod.class));
        }
    }

    @SqlContractTest
    void resendAndRevokeKeepTheRankRule(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.admin();
            Invitation peer = access.invite(EMAIL, "admin");

            assertThatThrownBy(() -> access.invitationService.resendInvitation(server, peer.getId(), ADMIN))
                .isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> access.staffService.deleteStaff(server, peer.getId(), ADMIN))
                .isInstanceOf(ForbiddenException.class);

            assertThat(access.ports.invitations().findById(peer.getId())).contains(peer);
            access.verifyStaffPanelsRefreshed(0);
            assertThat(access.staffService.deleteStaff(server, peer.getId(), OWNER)).isTrue();
            access.verifyStaffPanelsRefreshed(1);
            assertThat(access.ports.invitations().findById(peer.getId())).isEmpty();
        }
    }

    @SqlContractTest
    void removingStaffOffboardsInTheSameUnit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            AuthRepositories auth = AuthRepositories.on(database);
            Staff member = StaffPorts.member(EMAIL, "helper");
            access.ports.staff().insert(member);
            auth.sessions().insert(new PanelSession("a".repeat(64), EMAIL, "key-hash", null, null, NOW, NOW.plusSeconds(60),
                AuthMethod.EMAIL_CODE, false));

            assertThat(access.staffService.deleteStaff(server, member.getId(), OWNER)).isTrue();

            assertThat(access.ports.staff().findById(member.getId())).isEmpty();
            assertThat(auth.sessions().findByEmail(EMAIL, NOW)).isEmpty();
            verify(access.cache, times(1)).evict(server, EMAIL);
        }
    }

    @SqlContractTest
    void aFailedOffboardingKeepsTheStaffRow(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AccountOffboarding offboarding = mock(AccountOffboarding.class);
            doThrow(new IllegalStateException("offboarding failed")).when(offboarding).revokeAllAccess(server, EMAIL);
            Fixture access = fixture(database, offboarding);
            Staff member = StaffPorts.member(EMAIL, "helper");
            access.ports.staff().insert(member);

            assertThatThrownBy(() -> access.staffService.deleteStaff(server, member.getId(), OWNER))
                .isInstanceOf(IllegalStateException.class);

            assertThat(access.ports.staff().findById(member.getId())).isPresent();
            verify(access.cache, never()).evict(any(), anyString());
        }
    }

    @SqlContractTest
    void theOwnerLinkStoresARowEvenWhenTheOwnerUsernameIsTaken(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.ports.staff().insert(StaffPorts.member(EMAIL, "Admin"));

            MinecraftLinkOutcome outcome = access.minecraftStaffService.linkOwnMinecraftAccount(
                server, OWNER_EMAIL, MINECRAFT_UUID.toUpperCase(Locale.ROOT), "OwnerMc");

            assertThat(outcome).isEqualTo(MinecraftLinkOutcome.LINKED);
            assertThat(access.ports.staff().findByAssignedMinecraftUuid(MINECRAFT_UUID)).get().satisfies(owner -> {
                assertThat(owner.getEmail()).isEqualTo(OWNER_EMAIL);
                assertThat(owner.getUsername()).isEqualTo("Admin_2");
                assertThat(owner.getRoleId()).isEqualTo(RoleAuthorization.SUPER_ADMIN_ROLE_ID);
            });
            assertThat(access.minecraftStaffService.linkOwnMinecraftAccount(server, EMAIL, MINECRAFT_UUID, "Other"))
                .isEqualTo(MinecraftLinkOutcome.ASSIGNED_TO_OTHER);
        }
    }

    @SqlContractTest
    void paddedRoleIdsCannotSlipPastTheSuperAdminAndRankRules(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.admin();
            List<StaffRole> before = access.ports.roles().findAllOrdered();

            assertThat(access.roleService.deleteRole(server, "super-admin ", OWNER)).isFalse();
            assertThat(access.roleService.updateRole(server, "super-admin ", new RoleRequest("Taken", "Taken", List.of(), null), OWNER))
                .isEmpty();
            assertThat(access.roleService.updateRolePermissions(server, "super-admin ", List.of(), OWNER)).isFalse();
            access.roleService.reorderRoles(server, new ReorderRolesRequest(
                List.of(new ReorderRolesRequest.RoleOrderItem("super-admin ", 9))), ADMIN);

            assertThat(access.ports.roles().findAllOrdered()).isEqualTo(before);
        }
    }

    @SqlContractTest
    void aRoleInUseCannotBeDeleted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.ports.staff().insert(StaffPorts.member(EMAIL, "helper"));

            assertThatThrownBy(() -> access.roleService.deleteRole(server, "helper", OWNER))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("machineCode", RoleErrors.IN_USE);

            assertThat(access.ports.roles().findById("helper")).isPresent();
            assertThat(access.roleService.deleteRole(server, "moderator", OWNER)).isTrue();
        }
    }

    @SqlContractTest
    void seedingIsIdempotentAndKeepsEdits(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.roleService.updateRole(server, "helper", new RoleRequest("Trainee", "Edited", List.of("ticket.view.all"), null), OWNER);
            List<StaffRole> edited = access.ports.roles().findAllOrdered();

            access.roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

            assertThat(access.ports.roles().findAllOrdered()).isEqualTo(edited);
        }
    }

    @SqlContractTest
    void aRoleNeedsNoDescription(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);

            RoleResponse created = access.roleService.createRole(server, new RoleRequest("Builder", "", List.of("ticket.view.all"), null), OWNER);
            access.roleService.updateRole(server, "helper", new RoleRequest("Helper", "", List.of("ticket.view.all"), null), OWNER);

            assertThat(access.ports.roles().findById(created.id())).get().extracting(StaffRole::getDescription).isEqualTo("");
            assertThat(access.ports.roles().findById("helper")).get().extracting(StaffRole::getDescription).isEqualTo("");
        }
    }

    @SqlContractTest
    void theHelperViewPermissionCanBeRemovedForGood(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.view")).isTrue();

            access.roleService.updateRole(server, "helper",
                new RoleRequest("Helper", "No viewing", List.of("player.note", "player.warn"), null), OWNER);
            access.roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

            assertThat(access.ports.roles().findById("helper")).get().satisfies(helper ->
                assertThat(helper.getPermissions()).containsExactlyInAnyOrder("player.note", "player.warn"));
        }
    }

    @SqlContractTest
    void renamingARoleKeepsItsPermissions(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            List<String> permissions = access.ports.roles().findById("helper").orElseThrow().getPermissions();
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.view")).isTrue();

            access.roleService.updateRole(server, "helper", new RoleRequest("Trainee", "", permissions, null), OWNER);

            assertThat(access.permissionService.resolveRoleName(server, "helper")).isEqualTo("Trainee");
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.view")).isTrue();
        }
    }

    @SqlContractTest
    void theLastApplyPermissionOfARoleEndsWithItsPunishmentType(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            PunishmentTypeEditor types = access.storedPunishmentTypes(database);
            int ordinal = types.createPunishmentType(server, OWNER_EMAIL,
                PunishmentTypeSamples.withEveryLength(PunishmentType.builder().name("Lag machines").category("Gameplay").build()))
                .getOrdinal();
            access.setPermissions("helper", PermissionService.punishmentApplyPermissionId(ordinal));
            assertThat(access.permissionService.hasAnyPermissionWithPrefix(server, "helper", PermissionService.PUNISHMENT_APPLY_PREFIX))
                .isTrue();

            types.deletePunishmentType(server, OWNER_EMAIL, ordinal);

            assertThat(access.permissionService.hasAnyPermissionWithPrefix(server, "helper", PermissionService.PUNISHMENT_APPLY_PREFIX))
                .isFalse();
        }
    }

    @SqlContractTest
    void applyPermissionsAreKeyedByOrdinalSoARenameChangesNoRole(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.setPermissions("helper", "punishment.apply.20", "ticket.view.all");
            List<StaffRole> before = access.ports.roles().findAllOrdered();
            when(access.punishmentTypes.getPunishmentTypes(server)).thenReturn(List.of(
                PunishmentType.builder().name("Blacklist").ordinal(20).build(),
                PunishmentType.builder().name("5").ordinal(21).build()));

            assertThat(access.permissionService.getPunishmentPermissions(server)).extracting(Permission::id)
                .containsExactly("punishment.apply.20", "punishment.apply.21");
            assertThat(access.ports.roles().findAllOrdered()).isEqualTo(before);
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.apply.20")).isTrue();
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.apply.5")).isFalse();
            assertThat(access.permissionService.hasPermission(server, "helper", "punishment.apply.2")).isFalse();
        }
    }

    @SqlContractTest
    void aMemberManagerCannotTakeOverTheOwnerOrAnEqualRankThroughAMinecraftAccount(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.admin();
            Staff peer = StaffPorts.member("peer@example.com", "peer");
            peer.setRoleId("admin");
            access.ports.staff().insert(peer);
            access.knownPlayer(MINECRAFT_UUID, "Takeover");
            AssignMinecraftPlayerRequest takeover = new AssignMinecraftPlayerRequest(MINECRAFT_UUID, null);

            for (String victim : List.of(OWNER_EMAIL, "peer@example.com", ADMIN.email())) {
                assertThatThrownBy(() -> access.minecraftStaffService.assignMinecraftPlayer(server, victim, takeover, ADMIN))
                    .as(victim).isInstanceOf(ForbiddenException.class);
            }
            assertThat(access.ports.staff().findByAssignedMinecraftUuid(MINECRAFT_UUID)).isEmpty();
            assertThat(access.ports.staff().findByEmail(OWNER_EMAIL)).isEmpty();

            access.moderator();
            assertThat(access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, takeover, ADMIN)).isPresent();
            assertThat(access.ports.staff().findByAssignedMinecraftUuid(MINECRAFT_UUID)).get()
                .extracting(Staff::getEmail).isEqualTo(EMAIL);
        }
    }

    @SqlContractTest
    void reassigningAMinecraftAccountEndsTheSecondFactorAndLoginLinksOfTheOldOne(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            AuthRepositories auth = AuthRepositories.on(database);
            Staff moderator = access.moderator();
            access.knownPlayer(MINECRAFT_UUID, "First");
            access.knownPlayer(OTHER_MINECRAFT_UUID, "Second");
            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, new AssignMinecraftPlayerRequest(MINECRAFT_UUID, null), OWNER);
            access.ports.staff().createTwoFactorToken(MINECRAFT_UUID, "token-hash", "203.0.113.7", NOW);
            access.ports.staff().activateTwoFactorSession(moderator.getId(), "token-hash", "203.0.113.7", NOW.plusSeconds(86_400));
            auth.loginTokens().insert(PanelLoginToken.builder().id("link-1").tokenHash("link-hash").identityEmail(EMAIL)
                .minecraftUuid(MINECRAFT_UUID).expiresAt(NOW.plusSeconds(120)).createdAt(NOW).build());

            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL,
                new AssignMinecraftPlayerRequest(OTHER_MINECRAFT_UUID, null), OWNER);

            assertThat(access.ports.staff().findById(moderator.getId())).get().satisfies(stored -> {
                assertThat(stored.getAssignedMinecraftUuid()).isEqualTo(OTHER_MINECRAFT_UUID);
                assertThat(stored.getTwoFactorSessionIp()).isNull();
                assertThat(stored.getTwoFactorSessionExpiresAt()).isNull();
                assertThat(stored.isTwoFactorPendingDelivery()).isFalse();
            });
            assertThat(auth.loginTokens().consumeActive("link-hash", NOW)).isEmpty();
            assertThat(access.audits.entries()).filteredOn(entry -> entry.description().contains(OTHER_MINECRAFT_UUID))
                .singleElement().extracting(CommittedAudits.Entry::actorEmail).isEqualTo(OWNER_EMAIL);
        }
    }

    @SqlContractTest
    void aMinecraftAccountIsConfirmedOnlyByItsHolderOrTheOwner(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.admin();
            access.moderator();
            access.knownPlayer(MINECRAFT_UUID, "First");
            access.knownPlayer(OTHER_MINECRAFT_UUID, "Second");
            AssignMinecraftPlayerRequest first = new AssignMinecraftPlayerRequest(MINECRAFT_UUID, null);
            AssignMinecraftPlayerRequest second = new AssignMinecraftPlayerRequest(OTHER_MINECRAFT_UUID, null);

            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, first, ADMIN);
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, MINECRAFT_UUID)).isFalse();

            access.minecraftStaffService.linkOwnMinecraftAccount(server, EMAIL, MINECRAFT_UUID, "First");
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, MINECRAFT_UUID)).isTrue();
            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, first, ADMIN);
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, MINECRAFT_UUID)).isTrue();

            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, second, ADMIN);
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, MINECRAFT_UUID)).isFalse();
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, OTHER_MINECRAFT_UUID)).isFalse();

            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, second, OWNER);
            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, EMAIL, OTHER_MINECRAFT_UUID)).isTrue();

            access.minecraftStaffService.assignMinecraftPlayer(server, EMAIL, new AssignMinecraftPlayerRequest(null, null), OWNER);
            assertThat(access.ports.staff().findByEmail(EMAIL)).get().extracting(Staff::isMinecraftLinkConfirmed).isEqualTo(false);
        }
    }

    @SqlContractTest
    void theOwnersOwnLinkIsConfirmedEvenWhenItCreatesTheirRecord(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);

            access.minecraftStaffService.linkOwnMinecraftAccount(server, OWNER_EMAIL, MINECRAFT_UUID, "OwnerMc");

            assertThat(access.minecraftStaffService.isConfirmedAccountOf(server, OWNER_EMAIL, MINECRAFT_UUID)).isTrue();
        }
    }

    @SqlContractTest
    void aRenamedMemberKeepsTheirTicketsAndTheGameLearnsTheName(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();
            StaffPorts.insertTicket(database, "T-1");
            access.tickets.addAssignee("T-1", "original", NOW);

            assertThat(access.profileService.updateProfile(server, EMAIL, "fr", null)).isPresent();
            verify(access.timestamps, never()).updateStaffPermissionsTimestamp(any());
            access.verifyStaffPanelsRefreshed(1);
            assertThatThrownBy(() -> access.rename(server, EMAIL, "Admin"))
                .isInstanceOf(ValidationException.class);
            assertThat(access.assigneesOf("T-1")).containsExactly("original");

            assertThat(access.rename(server, EMAIL, "Nova")).isPresent();

            assertThat(access.assigneesOf("T-1")).containsExactly("nova");
            verify(access.timestamps, atLeastOnce()).updateStaffPermissionsTimestamp(server);
            access.verifyStaffPanelsRefreshed(2);
            verify(access.realtime, times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS);
        }
    }

    @SqlContractTest
    void aRemovedMemberLeavesNoAssignedTickets(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            StaffPorts.insertTicket(database, "T-1");
            access.tickets.addAssignee("T-1", "original", NOW);
            access.tickets.addAssignee("T-1", "someone else", NOW);

            assertThat(access.staffService.deleteStaff(server, moderator.getId(), OWNER)).isTrue();

            assertThat(access.assigneesOf("T-1")).containsExactly("someone else");
        }
    }

    @SqlContractTest
    void aRoleChangeRefreshesOpenPanelsOnceFromThePanelAndFromTheGame(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            access.ports.staff().insert(StaffPorts.member("trainee@example.com", "trainee"));

            assertThatThrownBy(() -> access.staffService.updateStaffRole(server, moderator.getId(), "Admin",
                new PerformerAuthority("trainee@example.com", "helper", false, true))).isInstanceOf(ForbiddenException.class);
            access.verifyStaffPanelsRefreshed(0);

            access.staffService.updateStaffRole(server, moderator.getId(), "Admin", OWNER);
            access.verifyStaffPanelsRefreshed(1);
            assertThat(access.minecraftStaffService.updateMinecraftStaffRole(server, moderator.getId(), "Helper", OWNER)).isTrue();
            access.verifyStaffPanelsRefreshed(2);
        }
    }

    @SqlContractTest
    void onlyTheOwnerMayBeNamedLikeTheOwner(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();

            for (String ownerName : List.of("Admin", "ADMIN", "Admin ", "A.dmin", "Ａｄｍｉｎ")) {
                assertThatThrownBy(() -> access.rename(server, EMAIL, ownerName))
                    .as(ownerName).isInstanceOf(ValidationException.class);
            }
            assertThat(access.profileService.updateProfile(server, OWNER_EMAIL, "fr", null)).get()
                .extracting(Staff::getUsername).isEqualTo(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME);
            assertThat(access.rename(server, OWNER_EMAIL, "TheOwner")).isPresent();
            assertThat(access.rename(server, OWNER_EMAIL, "Admin")).get()
                .extracting(StaffResponse::username).isEqualTo("Admin");
        }
    }

    @SqlContractTest
    void theOwnersProfileIsStoredOnItsFirstSaveAndReservedNamesAreRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);

            assertThat(access.profileService.updateProfile(server, OWNER_EMAIL, null, null)).isEmpty();
            assertThat(access.profileService.updateProfile(server, OWNER_EMAIL, "fr", "YYYY-MM-DD")).isPresent();

            assertThat(access.ports.staff().findByEmail(OWNER_EMAIL)).get().satisfies(owner -> {
                assertThat(owner.getUsername()).isEqualTo(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME);
                assertThat(owner.getLanguage()).isEqualTo("fr");
                assertThat(owner.getDateFormat()).isEqualTo("YYYY-MM-DD");
                assertThat(owner.getRoleId()).isEqualTo(RoleAuthorization.SUPER_ADMIN_ROLE_ID);
            });
            assertThatThrownBy(() -> access.rename(server, OWNER_EMAIL, " system "))
                .isInstanceOf(ValidationException.class);
            assertThat(access.profileService.updateProfile(server, "stranger@example.com", "fr", null)).isEmpty();
            assertThat(access.ports.staff().findAll()).hasSize(1);
        }
    }

    @SqlContractTest
    void chosenNamesAreTrimmedCheckedAndUniqueRegardlessOfLetterCase(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();
            access.ports.staff().insert(StaffPorts.member("other@example.com", "Bob"));

            assertThatThrownBy(() -> access.rename(server, EMAIL, "bob"))
                .isInstanceOfSatisfying(ConflictException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffUsernames.TAKEN_CODE));
            for (String invisible : List.of("bo\u200Bb", "bob\u0007", "   ")) {
                assertThatThrownBy(() -> access.rename(server, EMAIL, invisible))
                    .isInstanceOfSatisfying(ValidationException.class,
                        refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffUsernames.INVALID_CODE));
            }
            assertThat(access.rename(server, EMAIL, "  Zoë Doe ")).get()
                .extracting(StaffResponse::username).isEqualTo("Zoë Doe");
            assertThat(access.rename(server, EMAIL, "ZOë DOE")).get()
                .extracting(StaffResponse::username).isEqualTo("ZOë DOE");
        }
    }

    @SqlContractTest
    void aNameKeepsToLettersDigitsAndAFewSignsOfAnyAlphabet(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();

            for (String name : List.of("Мария", "さくら", "محمد", "प्रिया", "Jean-Luc_2", "St. John", "김 민준", "Иван Smith", "Νίκος",
                "さくらSan")) {
                assertThat(access.rename(server, EMAIL, name)).as(name).get().extracting(StaffResponse::username).isEqualTo(name);
            }
            for (String refused : List.of("No\u00A0va", "No  va", "No\u3164va", "modl.gg", "x.Example.com", "a/b", "[Nova](x)", "Nova✔",
                "n".repeat(65), "\u0301Nova", "\u0410dmin", "b\u0443teful", "\u0391dmin", "The \u0410dmin")) {
                assertThatThrownBy(() -> access.rename(server, EMAIL, refused)).as(refused)
                    .isInstanceOfSatisfying(ValidationException.class,
                        refusal -> assertThat(refusal.getMachineCode()).isEqualTo(StaffUsernames.INVALID_CODE));
            }
        }
    }

    @SqlContractTest
    void aNameThatLooksTakenOrIsARoleIsRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();
            access.ports.staff().insert(StaffPorts.member("other@example.com", "Ｂｏｂ"));

            access.ports.staff().insert(StaffPorts.member("third@example.com", "straße"));
            for (String taken : List.of("bob", "STRASSE")) {
                assertThatThrownBy(() -> access.rename(server, EMAIL, taken)).as(taken).isInstanceOf(ConflictException.class);
            }
            for (String role : List.of("Moderator", "super admin", "Super_Admin", "Helper")) {
                assertThatThrownBy(() -> access.rename(server, EMAIL, role)).as(role)
                    .isInstanceOfSatisfying(ValidationException.class,
                        refusal -> assertThat(refusal.getMachineCode()).isEqualTo(ReservedStaffNames.RESERVED_CODE));
            }
        }
    }

    @SqlContractTest
    void renamingFollowsTheRankRulesAndIsAudited(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.admin();
            access.moderator();
            access.rename(server, OWNER_EMAIL, "TheOwner");
            PerformerAuthority moderator = new PerformerAuthority(EMAIL, "moderator", false, true);

            assertThat(access.renameService.rename(server, EMAIL, "Nova", ADMIN)).isPresent();
            assertThat(access.renameService.rename(server, ADMIN.email(), "Boss", ADMIN)).isPresent();
            assertThatThrownBy(() -> access.renameService.rename(server, OWNER_EMAIL, "Boss 2", ADMIN)).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> access.renameService.rename(server, EMAIL, "Self", moderator)).isInstanceOf(ForbiddenException.class);

            assertThat(access.ports.staff().findByEmail(EMAIL)).get().extracting(Staff::getUsername).isEqualTo("Nova");
            assertThat(access.audits.entries()).extracting(CommittedAudits.Entry::description)
                .contains("Renamed staff member original to Nova").noneMatch(entry -> entry.contains("Boss 2"));
            assertThat(access.renameService.rename(server, "stranger@example.com", "Stranger", OWNER)).isEmpty();
        }
    }

    @SqlContractTest
    void anUnsupportedLanguageOrDateFormatIsRefusedInsteadOfIgnored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture access = fixture(database);
            access.moderator();

            assertThatThrownBy(() -> access.profileService.updateProfile(server, EMAIL, "tlh", null))
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffProfileService.LANGUAGE_UNSUPPORTED));
            assertThatThrownBy(() -> access.profileService.updateProfile(server, EMAIL, "fr", "D.M.Y"))
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffProfileService.DATE_FORMAT_UNSUPPORTED));
            assertThat(access.ports.staff().findByEmail(EMAIL)).get().extracting(Staff::getLanguage).isNotEqualTo("fr");
            assertThat(access.profileService.updateProfile(server, EMAIL, "de", "DD/MM/YYYY")).get()
                .extracting(Staff::getLanguage, Staff::getDateFormat).containsExactly("de", "DD/MM/YYYY");
        }
    }

    @SqlContractTest
    void aProfileSaveRacingADemotionKeepsTheDemotion(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();

            Optional<Staff> saved = StaffPorts.whileUncommitted(database,
                () -> access.staffService.updateStaffRole(server, moderator.getId(), "Helper", OWNER),
                () -> access.profileService.updateProfile(server, EMAIL, "fr", null));

            assertThat(saved).get().extracting(Staff::getRoleId).isEqualTo("helper");
            assertThat(access.ports.staff().findById(moderator.getId())).get().satisfies(stored -> {
                assertThat(stored.getRoleId()).isEqualTo("helper");
                assertThat(stored.getLanguage()).isEqualTo("fr");
            });
        }
    }

    @SqlContractTest
    void aDemotionRacingAProfileSaveKeepsTheProfile(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();

            StaffPorts.whileUncommitted(database,
                () -> access.profileService.updateProfile(server, EMAIL, "fr", null),
                () -> access.staffService.updateStaffRole(server, moderator.getId(), "Helper", OWNER));

            assertThat(access.ports.staff().findById(moderator.getId())).get().satisfies(stored -> {
                assertThat(stored.getRoleId()).isEqualTo("helper");
                assertThat(stored.getLanguage()).isEqualTo("fr");
            });
        }
    }

    @SqlContractTest
    void aDemotionRacingAPromotionCannotOverwriteIt(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();
            Staff moderator = access.moderator();

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.staffService.updateStaffRole(server, moderator.getId(), "Admin", OWNER),
                () -> isRefused(() -> access.staffService.updateStaffRole(server, moderator.getId(), "Helper", ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.staff().findById(moderator.getId())).get().extracting(Staff::getRoleId).isEqualTo("admin");
        }
    }

    @SqlContractTest
    void aRemovalRacingAPromotionIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();
            Staff moderator = access.moderator();

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.staffService.updateStaffRole(server, moderator.getId(), "Admin", OWNER),
                () -> isRefused(() -> access.staffService.deleteStaff(server, moderator.getId(), ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.staff().findById(moderator.getId())).isPresent();
        }
    }

    @SqlContractTest
    void aRemovalRacingARenameLeavesNoTicketOnEitherName(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            StaffPorts.insertTicket(database, "T-1");
            access.tickets.addAssignee("T-1", "original", NOW);

            boolean removed = StaffPorts.whileUncommitted(database,
                () -> access.rename(server, EMAIL, "renamed"),
                () -> access.staffService.deleteStaff(server, moderator.getId(), OWNER));

            assertThat(removed).isTrue();
            assertThat(access.assigneesOf("T-1")).isEmpty();
            assertThat(access.ports.staff().findById(moderator.getId())).isEmpty();
        }
    }

    @SqlContractTest
    void aRenameRacingAnotherRenameTakesTheTicketsAlong(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            StaffPorts.insertTicket(database, "T-1");
            access.tickets.addAssignee("T-1", "original", NOW);

            StaffPorts.whileUncommitted(database,
                () -> access.rename(server, EMAIL, "second"),
                () -> access.rename(server, EMAIL, "third"));

            assertThat(access.ports.staff().findById(moderator.getId())).get().extracting(Staff::getUsername).isEqualTo("third");
            assertThat(access.assigneesOf("T-1")).containsExactly("third");
        }
    }

    @SqlContractTest
    void aRenameRacingAnAssignmentTakesTheNewTicketAlong(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.moderator();
            StaffPorts.insertTicket(database, "T-1");

            StaffPorts.whileUncommitted(database,
                () -> access.assignments.assignSelf(server, "T-1", EMAIL),
                () -> access.rename(server, EMAIL, "renamed"));

            assertThat(access.assigneesOf("T-1")).containsExactly("renamed");
        }
    }

    @SqlContractTest
    void anAssignmentRacingARenameIsMadeUnderTheNewName(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.moderator();
            StaffPorts.insertTicket(database, "T-1");

            List<String> assigned = StaffPorts.whileUncommitted(database,
                () -> access.rename(server, EMAIL, "renamed"),
                () -> access.assignments.assignSelf(server, "T-1", EMAIL));

            assertThat(assigned).containsExactly("renamed");
            assertThat(access.assigneesOf("T-1")).containsExactly("renamed");
        }
    }

    @SqlContractTest
    void aRemovalRacingAnAssignmentLeavesNoTicketBehind(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            StaffPorts.insertTicket(database, "T-1");

            boolean removed = StaffPorts.whileUncommitted(database,
                () -> access.assignments.assignSelf(server, "T-1", EMAIL),
                () -> access.staffService.deleteStaff(server, moderator.getId(), OWNER));

            assertThat(removed).isTrue();
            assertThat(access.assigneesOf("T-1")).isEmpty();
        }
    }

    @SqlContractTest
    void anAssignmentRacingARemovalIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff moderator = access.moderator();
            StaffPorts.insertTicket(database, "T-1");

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.staffService.deleteStaff(server, moderator.getId(), OWNER),
                () -> isRefused(() -> access.assignments.assignSelf(server, "T-1", EMAIL)));

            assertThat(refused).isTrue();
            assertThat(access.assigneesOf("T-1")).isEmpty();
        }
    }

    @SqlContractTest
    void aPerformerDemotedMidRequestCannotUseTheirOldRank(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff admin = access.admin();
            Staff moderator = access.moderator();

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.staffService.updateStaffRole(server, admin.getId(), "Helper", OWNER),
                () -> isRefused(() -> access.staffService.updateStaffRole(server, moderator.getId(), "Helper", ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.staff().findById(moderator.getId())).get().extracting(Staff::getRoleId).isEqualTo("moderator");
        }
    }

    @SqlContractTest
    void aGrantRacingThePromotionOfThatRoleIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();
            Staff helper = StaffPorts.member(EMAIL, "helper");
            access.ports.staff().insert(helper);

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.roleService.reorderRoles(server, order("moderator", 1), OWNER),
                () -> isRefused(() -> access.staffService.updateStaffRole(server, helper.getId(), "Moderator", ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.staff().findById(helper.getId())).get().extracting(Staff::getRoleId).isEqualTo("helper");
        }
    }

    @SqlContractTest
    void aReorderRacingThePromotionOfItsTargetIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.roleService.reorderRoles(server, order("moderator", 1), OWNER),
                () -> isRefused(() -> access.roleService.reorderRoles(server, order("moderator", 5), ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.roles().findById("moderator")).get().extracting(StaffRole::getOrder).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aReorderRacingTheDemotionOfThePerformersRoleIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.roleService.reorderRoles(server, order("admin", 8), OWNER),
                () -> isRefused(() -> access.roleService.reorderRoles(server, order("moderator", 5), ADMIN)));

            assertThat(refused).isTrue();
            assertThat(access.ports.roles().findById("moderator")).get().extracting(StaffRole::getOrder).isEqualTo(2);
        }
    }

    @SqlContractTest
    void anInvitationRacingThePromotionOfItsRoleIsRefused(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.admin();
            InviteStaffRequest request = new InviteStaffRequest(EMAIL, null, "Moderator");

            InvitationRefusal refusal = StaffPorts.whileUncommitted(database,
                () -> access.roleService.reorderRoles(server, order("moderator", 1), OWNER),
                () -> refusalOf(() -> access.invitationService.sendInvitations(server, request, ADMIN)));

            assertThat(refusal.status()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(access.ports.invitations().findActive(NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void aRoleDeletionRacingItsAssignmentSeesTheAssignment(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            Staff helper = StaffPorts.member(EMAIL, "helper");
            access.ports.staff().insert(helper);

            boolean refused = StaffPorts.whileUncommitted(database,
                () -> access.staffService.updateStaffRole(server, helper.getId(), "Moderator", OWNER),
                () -> {
                    try {
                        access.roleService.deleteRole(server, "moderator", OWNER);
                        return false;
                    } catch (ConflictException inUse) {
                        return true;
                    }
                });

            assertThat(refused).isTrue();
            assertThat(access.ports.roles().findById("moderator")).isPresent();
        }
    }

    @SqlContractTest
    void oppositeReordersTakeTheirLocksInOneOrderAndNeverRetry(DialectTarget target) throws Exception {
        AtomicInteger retries = new AtomicInteger();
        WriteAttemptHook countRetries = attempt -> {
            if (attempt > 1) {
                retries.incrementAndGet();
            }
        };
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countRetries)) {
            Fixture access = fixture(database);
            List<ReorderRolesRequest.RoleOrderItem> forwards = List.of(
                new ReorderRolesRequest.RoleOrderItem("admin", 1),
                new ReorderRolesRequest.RoleOrderItem("helper", 3),
                new ReorderRolesRequest.RoleOrderItem("moderator", 2));

            StaffPorts.simultaneously(CALLERS, caller -> {
                access.roleService.reorderRoles(server,
                    new ReorderRolesRequest(caller % 2 == 0 ? forwards : forwards.reversed()), OWNER);
                return caller;
            });

            assertThat(retries).hasValue(0);
        }
    }

    @SqlContractTest
    void theStaffListTakesTheSameStatementsForAnyNumberOfStaff(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture access = fixture(database);
            access.ports.staff().insert(StaffPorts.member("first@example.com", "first"));
            int forOne = statementsToListStaff(database, access);
            database.unitOfWork().write(() -> {
                for (int index = 0; index < 40; index++) {
                    Staff member = StaffPorts.member(index + "@example.com", "member" + index);
                    member.setRoleId("custom-" + index);
                    access.ports.staff().insert(member);
                }
            });

            assertThat(statementsToListStaff(database, access)).isEqualTo(forOne);
        }
    }

    private int statementsToListStaff(SqlTestDatabase database, Fixture access) {
        AtomicInteger statements = new AtomicInteger();
        DSLContext counted = DSL.using(database.dsl().configuration()
            .deriveAppending(ExecuteListener.onExecuteStart(context -> statements.incrementAndGet())));
        StaffRoleRepository countedRoles =
            new JooqStaffRoleRepository(counted, database.unitOfWork(), database.insertIfAbsent(), database.dialect());
        StaffRepository countedStaff =
            new JooqStaffRepository(counted, database.unitOfWork(), database.insertIfAbsent(), database.dialect());
        PermissionService countedPermissions = new PermissionService(countedRoles, mock(PunishmentTypeService.class), countedStaff);
        RoleAuthorization countedAuthorization = new RoleAuthorization(countedPermissions, countedStaff, access.cache);
        StaffService counting = new StaffService(
            new JooqInvitationRepository(counted, database.unitOfWork()),
            countedStaff,
            countedPermissions,
            countedAuthorization,
            new EffectiveStaffRoles(countedPermissions, countedAuthorization),
            mock(RankLocks.class),
            mock(AccountOffboarding.class),
            access.generalSettings,
            mock(AssignedTickets.class),
            mock(StaffChanges.class),
            access.auditor,
            database.unitOfWork(),
            database.clock());

        counting.getStaffForPanel(server, OWNER);
        return statements.get();
    }

    private static boolean isRefused(Runnable write) {
        try {
            write.run();
            return false;
        } catch (ForbiddenException refused) {
            return true;
        }
    }

    private static InvitationRefusal refusalOf(Runnable invite) {
        try {
            invite.run();
        } catch (InvitationRefusedException refused) {
            return refused.getRefusal();
        }
        throw new AssertionError("The invitation was sent");
    }

    private static ReorderRolesRequest order(String roleId, int order) {
        return new ReorderRolesRequest(List.of(new ReorderRolesRequest.RoleOrderItem(roleId, order)));
    }

    private Fixture fixture(SqlTestDatabase database) {
        return fixture(database, offboarding(database, AuthRepositories.on(database)));
    }

    private Fixture passwordFixture(SqlTestDatabase database) {
        return prepared(new Fixture(database, offboarding(database, AuthRepositories.on(database)),
            SignInSettingsStub.with(new SignInSettings(SignInMethod.PASSWORD, false))));
    }

    private static AccountOffboarding offboarding(SqlTestDatabase database, AuthRepositories auth) {
        return new AccountOffboarding(auth.sessions(), auth.credentials(), auth.challenges(), auth.authCodes(),
            auth.loginTokens(), auth.linkCodes(), auth.passwords(), auth.totp(), auth.resetTokens(), mock(MinecraftAccountAssignments.class),
            database.unitOfWork(), database.clock());
    }

    private Fixture fixture(SqlTestDatabase database, AccountOffboarding offboarding) {
        return prepared(new Fixture(database, offboarding, SignInSettingsStub.emailCode()));
    }

    private Fixture prepared(Fixture fixture) {
        fixture.roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());
        when(fixture.punishmentTypes.getPunishmentTypes(server)).thenReturn(List.of(
            PunishmentType.builder().name("Old Name").ordinal(20).build(),
            PunishmentType.builder().name("New Name").ordinal(21).build()));
        when(fixture.generalSettings.getGeneralSettings(any()))
            .thenReturn(GeneralSettings.builder().defaultLanguage("de").build());
        return fixture;
    }

    private static final class Fixture {
        private final StaffPorts ports;
        private final OneTimeCodeCodec codec = new OneTimeCodeCodec(() -> "invitation-test-secret");
        private final StaffLookupCache cache = mock(StaffLookupCache.class);
        private final GeneralSettingsService generalSettings = mock(GeneralSettingsService.class);
        private final CommittedAudits audits;
        private final PanelActionAuditor auditor;
        private final EmailService emailService = mock(EmailService.class);
        private final PunishmentTypeService punishmentTypes = mock(PunishmentTypeService.class);
        private final PlayerRepository players = mock(PlayerRepository.class);
        private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        private final ServerTimestampService timestamps = mock(ServerTimestampService.class);
        private final PasswordHasher passwordHasher = mock(PasswordHasher.class);
        private final DSLContext dsl;
        private final StaffCredentialRepository passwords;
        private final TicketRepository tickets;
        private final PermissionService permissionService;
        private final RoleAuthorization roleAuthorization;
        private final RoleService roleService;
        private final StaffService staffService;
        private final InvitationService invitationService;
        private final StaffProfileService profileService;
        private final StaffRenameService renameService;
        private final TicketAssignmentService assignments;
        private final MinecraftStaffService minecraftStaffService;
        private final ImportedStaffAccounts importedAccounts;

        private Fixture(SqlTestDatabase database, AccountOffboarding offboarding, SignInSettingsService signInSettings) {
            dsl = database.dsl();
            passwords = AuthRepositories.on(database).passwords();
            tickets = new JooqTicketRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.upserts(),
                database.childRows(), database.jsonColumns());
            when(passwordHasher.hash(anyString())).thenAnswer(call -> CredentialServices.HASH_PREFIX + call.getArgument(0));
            audits = CommittedAudits.in(database.unitOfWork());
            auditor = audits.auditor();
            ports = StaffPorts.on(database);
            permissionService = new PermissionService(ports.roles(), punishmentTypes, ports.staff());
            roleAuthorization = new RoleAuthorization(permissionService, ports.staff(), cache);
            RankLocks rankLocks = new RankLocks(ports.staff(), ports.roles());
            roleService = new RoleService(ports.roles(), ports.staff(), permissionService, roleAuthorization, rankLocks, timestamps,
                mock(RealtimeEventPublisher.class), auditor, database.unitOfWork(), database.clock());
            StaffChanges changes = new StaffChanges(database.unitOfWork(), cache, timestamps, realtime);
            EffectiveStaffRoles effectiveRoles = new EffectiveStaffRoles(permissionService, roleAuthorization);
            TicketPanelInvalidation ticketPanels = new TicketPanelInvalidation(database.unitOfWork(), realtime);
            AssignedTickets assignedTickets = new AssignedTickets(tickets, ticketPanels);
            staffService = new StaffService(ports.invitations(), ports.staff(), permissionService, roleAuthorization, effectiveRoles,
                rankLocks, offboarding, generalSettings, assignedTickets, changes, auditor, database.unitOfWork(), database.clock());
            OwnerStaffRecords owners = new OwnerStaffRecords(ports.staff(), changes, database.clock());
            profileService = new StaffProfileService(ports.staff(), owners, changes, database.unitOfWork(), database.clock());
            renameService = new StaffRenameService(ports.staff(), owners, assignedTickets, permissionService, roleAuthorization,
                rankLocks, changes, auditor, database.unitOfWork(), database.clock());
            assignments = new TicketAssignmentService(tickets, new AssigneeNames(ports.staff(), owners, database.clock()),
                mock(TicketChangeAuthorizer.class), auditor, ticketPanels, database.unitOfWork(), database.clock());
            importedAccounts = new ImportedStaffAccounts(ports.staff(), owners, database.clock());
            IdGenerator idGenerator = mock(IdGenerator.class);
            when(idGenerator.generateToken()).thenReturn(TOKEN);
            invitationService = new InvitationService(ports.staff(), ports.invitations(), staffService, emailService, idGenerator,
                codec, mock(PublicUrls.class), mock(EmailCapability.class), permissionService, roleAuthorization, rankLocks, changes, auditor,
                passwords, new AccountPasswords(passwordHasher), signInSettings,
                database.unitOfWork(), database.clock());
            MinecraftAccountAssignments minecraftAssignments = new MinecraftAccountAssignments(ports.staff(), owners,
                new LoginLinkRevocation(AuthRepositories.on(database).loginTokens(), database.unitOfWork()), changes,
                auditor, database.clock());
            minecraftStaffService = new MinecraftStaffService(ports.staff(), players, mock(PunishmentRepository.class),
                mock(PlayerService.class), permissionService, roleAuthorization, effectiveRoles, staffService, rankLocks,
                minecraftAssignments, database.unitOfWork(), database.clock());
        }

        private Optional<StaffResponse> rename(Server server, String email, String name) {
            return renameService.rename(server, email, name, OWNER);
        }

        private Staff admin() {
            Staff admin = StaffPorts.member(ADMIN.email(), "admin");
            admin.setRoleId("admin");
            ports.staff().insert(admin);
            return admin;
        }

        private Staff moderator() {
            Staff moderator = StaffPorts.member(EMAIL, "original");
            moderator.setRoleId("moderator");
            ports.staff().insert(moderator);
            return moderator;
        }

        private void knownPlayer(String minecraftUuid, String username) {
            Player player = Player.builder()
                .minecraftUuid(UUID.fromString(minecraftUuid))
                .usernames(new ArrayList<>(List.of(new UsernameEntry(username, NOW))))
                .build();
            when(players.findByMinecraftUuid(minecraftUuid, PlayerParts.USERNAMES)).thenReturn(Optional.of(player));
        }

        private void setPermissions(String roleId, String... permissions) {
            StaffRole role = ports.roles().findById(roleId).orElseThrow();
            role.setPermissions(List.of(permissions));
            ports.roles().save(role);
            permissionService.evictPermissionCache();
        }

        private PunishmentTypeEditor storedPunishmentTypes(SqlTestDatabase database) {
            PunishmentTypeCatalog catalog = new PunishmentTypeCatalog(
                new JooqSettingsRepository(database.dsl(), database.insertIfAbsent(), database.upserts(), database.clock()),
                database.unitOfWork(), database.jsonColumns(), database.clock());
            PunishmentTypeService storedTypes = new PunishmentTypeService(catalog);
            when(punishmentTypes.getPunishmentTypes(any())).thenAnswer(call -> storedTypes.getPunishmentTypes(call.getArgument(0)));
            PunishmentTypeEditor editor = new PunishmentTypeEditor(catalog, timestamps, database.unitOfWork(),
                mock(AIModerationSettingsService.class), mock(MuteRuleChangePublisher.class), permissionService, auditor);
            editor.seedDefaultTypes(TestServers.server("Test", OWNER_EMAIL));
            return editor;
        }

        private List<String> assigneesOf(String ticketId) {
            return dsl.selectFrom(TICKET_ASSIGNEES)
                .where(TICKET_ASSIGNEES.TICKET_ID.eq(ticketId))
                .orderBy(TICKET_ASSIGNEES.ASSIGNEE)
                .fetch(TICKET_ASSIGNEES.ASSIGNEE);
        }

        private void verifyStaffPanelsRefreshed(int times) {
            verify(realtime, times(times)).invalidatePanel(any(), eq(PanelResource.PANEL_RESOURCE_STAFF));
        }

        private String refusedName(String username) {
            return refused(username).getMachineCode();
        }

        private String refusedInvitation() {
            return refused("Nova").getMessage();
        }

        private BaseApplicationException refused(String username) {
            try {
                invitationService.acceptInvitation(TestServers.server("Test", OWNER_EMAIL), TOKEN, null, username);
            } catch (BaseApplicationException refused) {
                return refused;
            }
            throw new AssertionError("The invitation was accepted");
        }

        private Invitation invite(String email, String roleId) {
            return inviteFrom(null, email, roleId);
        }

        private Invitation inviteFrom(@Nullable String senderId, String email, String roleId) {
            Invitation invitation = Invitation.builder()
                .email(email)
                .roleId(roleId)
                .invitedById(senderId)
                .tokenHash(codec.hash(TOKEN))
                .expiresAt(NOW.plusSeconds(3600))
                .createdAt(NOW)
                .updatedAt(NOW)
                .build();
            ports.invitations().insert(invitation);
            return invitation;
        }
    }
}
