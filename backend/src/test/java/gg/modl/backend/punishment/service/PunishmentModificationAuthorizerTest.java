package gg.modl.backend.punishment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PunishmentModificationAuthorizerTest {
    private static final Server SERVER = TestServers.server("server", "admin@example.com");
    private static final String EMAIL = "staff@example.com";
    private static final String ROLE = "role";
    private static final Set<PunishmentModificationType> PARDONS =
        EnumSet.of(PunishmentModificationType.MANUAL_PARDON, PunishmentModificationType.APPEAL_ACCEPT);
    private static final Set<PunishmentModificationType> DURATION_CHANGES =
        EnumSet.of(PunishmentModificationType.MANUAL_DURATION_CHANGE, PunishmentModificationType.APPEAL_DURATION_CHANGE);
    private static final Set<PunishmentModificationType> OPTION_CHANGES = EnumSet.of(
        PunishmentModificationType.SET_ALT_BLOCKING_TRUE,
        PunishmentModificationType.SET_ALT_BLOCKING_FALSE,
        PunishmentModificationType.SET_WIPING_TRUE,
        PunishmentModificationType.SET_WIPING_FALSE,
        PunishmentModificationType.SET_VOICE_MUTE_TRUE,
        PunishmentModificationType.SET_VOICE_MUTE_FALSE);
    private static final Set<PunishmentModificationType> NEVER_FROM_THE_PANEL = EnumSet.of(
        PunishmentModificationType.SYSTEM_PARDON,
        PunishmentModificationType.ROLLBACK,
        PunishmentModificationType.AUTOMATED_CONFIRMED);
    private static final Map<String, Set<PunishmentModificationType>> ALLOWED = Map.of(
        "punishment.modify.pardon", PARDONS,
        "punishment.modify.duration", DURATION_CHANGES,
        "punishment.modify.options", OPTION_CHANGES,
        "punishment.modify.note", Set.of(),
        "punishment.modify.evidence", Set.of(),
        "punishment.modify.tickets", Set.of(),
        "punishment.view", Set.of(),
        "punishment.modify", EnumSet.complementOf(EnumSet.copyOf(NEVER_FROM_THE_PANEL)));

    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final MinecraftIssuerAuthorizer issuers = mock(MinecraftIssuerAuthorizer.class);
    private final PunishmentModificationAuthorizer authorizer = new PunishmentModificationAuthorizer(roles, permissions, issuers);

    static Stream<Arguments> everyPermissionAndType() {
        return ALLOWED.keySet().stream().flatMap(permission -> Arrays.stream(PunishmentModificationType.values())
            .map(type -> Arguments.of(permission, type)));
    }

    @ParameterizedTest
    @MethodSource("everyPermissionAndType")
    void eachPermissionAllowsOnlyItsOwnTypes(String held, PunishmentModificationType type) {
        staffHolding(held);

        if (NEVER_FROM_THE_PANEL.contains(type)) {
            assertThatThrownBy(() -> require(type, null)).isInstanceOf(ValidationException.class);
        } else if (ALLOWED.get(held).contains(type)) {
            assertThatCode(() -> require(type, null)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> require(type, null)).isInstanceOf(ForbiddenException.class);
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"SYSTEM_PARDON", "ROLLBACK", "AUTOMATED_CONFIRMED"})
    void systemTypesAreRefusedEvenForTheOwner(PunishmentModificationType type) {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(new RoleAuthorization.PerformerAuthority(EMAIL, null, true, true));

        assertThatThrownBy(() -> require(type, null)).isInstanceOf(ValidationException.class);
    }

    @Test
    void mayPardonNeedsThePardonPermission() {
        staffHolding("punishment.modify.pardon");
        assertThatCode(() -> authorizer.requireMayPardon(SERVER, EMAIL)).doesNotThrowAnyException();

        staffHolding("punishment.modify.duration");
        assertThatThrownBy(() -> authorizer.requireMayPardon(SERVER, EMAIL)).isInstanceOf(ForbiddenException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.PUNISHMENT_VIEW, PermissionService.PUNISHMENT_MODIFY_PARDON,
        PermissionService.PUNISHMENT_MODIFY})
    void mayConfirmNeedsPunishmentModify(String permission) {
        staffHolding(permission);

        if (permission.equals(PermissionService.PUNISHMENT_MODIFY)) {
            assertThatCode(() -> authorizer.requireMayConfirm(SERVER, EMAIL)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> authorizer.requireMayConfirm(SERVER, EMAIL)).isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    void anUnidentifiedCallerMayNotConfirm() {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        assertThatThrownBy(() -> authorizer.requireMayConfirm(SERVER, EMAIL)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theAppealPermissionAloneCannotRejectAnAppealThroughThePunishment() {
        staffHolding(PermissionService.APPEAL_MODIFY);

        assertThatThrownBy(() -> require(PunishmentModificationType.APPEAL_REJECT, "APPEAL-1"))
            .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aPardonPermissionAloneCannotCloseAnAppeal() {
        staffHolding("punishment.modify.pardon");

        assertThatThrownBy(() -> require(PunishmentModificationType.APPEAL_ACCEPT, "APPEAL-1")).isInstanceOf(ForbiddenException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.APPEAL_MODIFY, PermissionService.TICKET_REPLY_ALL})
    void appealHandlersWhoMayPardonCanAcceptAnAppeal(String appealPermission) {
        staffHolding("punishment.modify.pardon", appealPermission);

        assertThatCode(() -> require(PunishmentModificationType.APPEAL_ACCEPT, "APPEAL-1")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.APPEAL_MODIFY, PermissionService.TICKET_REPLY_ALL,
        PermissionService.PUNISHMENT_VIEW, PermissionService.PUNISHMENT_MODIFY_DURATION})
    void approvingAnAppealWithoutThePardonPermissionIsRefusedWithItsCode(String permission) {
        staffHolding(permission);

        assertThatThrownBy(() -> require(PunishmentModificationType.APPEAL_ACCEPT, "APPEAL-1"))
            .isInstanceOfSatisfying(ForbiddenException.class, refused -> assertThat(refused.getMachineCode())
                .isEqualTo(PunishmentModificationAuthorizer.APPROVAL_NEEDS_PARDON));
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_PARDON})
    void pardonOrFullModifyMayApprove(String permission) {
        staffHolding(permission);

        assertThatCode(() -> require(PunishmentModificationType.APPEAL_ACCEPT, null)).doesNotThrowAnyException();
    }

    @Test
    void theOwnerMayApprove() {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(new RoleAuthorization.PerformerAuthority(EMAIL, null, true, true));

        assertThatCode(() -> require(PunishmentModificationType.APPEAL_ACCEPT, "APPEAL-1")).doesNotThrowAnyException();
    }

    @Test
    void anUnidentifiedCallerCannotApprove() {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        assertThatThrownBy(() -> require(PunishmentModificationType.APPEAL_ACCEPT, "APPEAL-1")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void fullModifyStillDecidesAppeals() {
        staffHolding("punishment.modify");

        assertThatCode(() -> require(PunishmentModificationType.APPEAL_REJECT, "APPEAL-1")).doesNotThrowAnyException();
    }

    @Test
    void aDecisionWithAReplyNeedsTheTicketReplyPermission() {
        staffHolding(PermissionService.PUNISHMENT_MODIFY);
        AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "Reviewed.", null, null, null);

        assertThatThrownBy(() -> authorizer.requirePermitted(SERVER, EMAIL,
            new AddModificationRequest(PunishmentModificationType.APPEAL_REJECT, null, null, null, null, "APPEAL-1", reply)))
            .isInstanceOf(ForbiddenException.class);

        staffHolding(PermissionService.PUNISHMENT_MODIFY, PermissionService.TICKET_REPLY_ALL);
        assertThatCode(() -> authorizer.requirePermitted(SERVER, EMAIL,
            new AddModificationRequest(PunishmentModificationType.APPEAL_REJECT, null, null, null, null, "APPEAL-1", reply)))
            .doesNotThrowAnyException();
    }

    @Test
    void aDecisionWithAReplyNeedsNoTicketClosePermission() {
        staffHolding(PermissionService.PUNISHMENT_MODIFY_PARDON, PermissionService.TICKET_REPLY_ALL);

        assertThatCode(() -> authorizer.requirePermitted(SERVER, EMAIL, new AddModificationRequest(
            PunishmentModificationType.APPEAL_ACCEPT, null, null, null, null, "APPEAL-1", new AddReplyRequest(new TicketAuthor("Mod", null), "Accepted.", null, "Pardon", null))))
            .doesNotThrowAnyException();
    }

    @Test
    void anUnidentifiedCallerIsRefused() {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        assertThatThrownBy(() -> require(PunishmentModificationType.MANUAL_PARDON, null)).isInstanceOf(ForbiddenException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.PUNISHMENT_MODIFY_DURATION, PermissionService.PUNISHMENT_MODIFY_PARDON,
        PermissionService.PUNISHMENT_VIEW})
    void shorteningFromThePanelNeedsBothDurationAndPardon(String permission) {
        staffHolding(permission);

        assertThatThrownBy(() -> authorizer.shorteningBy(SERVER, EMAIL).require())
            .isInstanceOfSatisfying(ForbiddenException.class, refused -> assertThat(refused.getMachineCode())
                .isEqualTo(PunishmentShortening.NEEDS_PARDON));
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionService.PUNISHMENT_MODIFY, "punishment.modify.duration|punishment.modify.pardon"})
    void durationWithPardonOrFullModifyMayShorten(String held) {
        staffHolding(held.split("\\|"));

        assertThatCode(() -> authorizer.shorteningBy(SERVER, EMAIL).require()).doesNotThrowAnyException();
    }

    @Test
    void theOwnerMayShorten() {
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(new RoleAuthorization.PerformerAuthority(EMAIL, null, true, true));

        assertThatCode(() -> authorizer.shorteningBy(SERVER, EMAIL).require()).doesNotThrowAnyException();
    }

    @Test
    void shorteningInGameAsksTheIssuerForBothPermissions() {
        MinecraftIssuer moderator = MinecraftIssuer.of("staff-1", false);
        when(issuers.permissionsOf(SERVER, moderator)).thenReturn(Set.of(PermissionService.PUNISHMENT_MODIFY_DURATION)::contains);

        assertThatThrownBy(() -> authorizer.shorteningBy(SERVER, moderator).require())
            .isInstanceOfSatisfying(ForbiddenException.class, refused -> assertThat(refused.getMachineCode())
                .isEqualTo(PunishmentShortening.NEEDS_PARDON));

        when(issuers.permissionsOf(SERVER, moderator)).thenReturn(Set.of(PermissionService.PUNISHMENT_MODIFY_DURATION,
            PermissionService.PUNISHMENT_MODIFY_PARDON)::contains);
        assertThatCode(() -> authorizer.shorteningBy(SERVER, moderator).require()).doesNotThrowAnyException();
    }

    @Test
    void oneShorteningResolvesItsPerformerOnceHoweverManyBansItChecks() {
        staffHolding(PermissionService.PUNISHMENT_MODIFY);
        PunishmentShortening shortening = authorizer.shorteningBy(SERVER, EMAIL);

        shortening.require();
        shortening.require();
        shortening.require();

        verify(roles, times(1)).panelPerformer(SERVER, EMAIL);
    }

    @Test
    void aShorteningThatIsNeverNeededResolvesNoPerformer() {
        authorizer.shorteningBy(SERVER, EMAIL);

        verifyNoInteractions(roles);
    }

    private void staffHolding(String... held) {
        List<String> granted = List.of(held);
        when(roles.panelPerformer(SERVER, EMAIL)).thenReturn(new RoleAuthorization.PerformerAuthority(EMAIL, ROLE, false, true));
        when(permissions.hasPermission(eq(SERVER), eq(ROLE), anyString())).thenAnswer(call ->
            granted.stream().anyMatch(permission -> RoleAuthorization.permissionImplies(permission, call.getArgument(2))));
    }

    private void require(PunishmentModificationType type, @Nullable String appealTicketId) {
        authorizer.requirePermitted(SERVER, EMAIL, new AddModificationRequest(type, null, null, null, null, appealTicketId));
    }
}
