package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.change;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.LifecycleHarness.NOW;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutomatedJudgementDecisionsTest {
    private static final String ID = "PUNISH01";
    private static final PunishmentIssuer STAFF = PunishmentIssuer.staff("Moderator", "staff-1");

    private final LifecycleHarness harness = new LifecycleHarness();
    private final Server server = TestServers.server("server", "admin@example.com");

    @Test
    void confirmingAppendsTheConfirmationAndPublishesOneAgreeingDecision() {
        Punishment automated = automated();
        harness.store(automated);

        harness.mutations.confirmAutomated(server, PLAYER_UUID, ID, STAFF, "looks right");

        verify(harness.punishments).appendModification(eq(ID), eq(4),
            argThat(modification -> PunishmentModificationType.confirmsAutomated(modification.type())
                && "staff-1".equals(modification.issuerId()) && "looks right".equals(modification.reason())),
            eq(PunishmentPatch.NONE), eq(List.of()));
        assertThat(harness.published).containsExactly(decided(JudgementOutcome.CONFIRMED));
        verify(harness.realtime).punishmentDetailsChanged(eq(server), any());
        verify(harness.realtime, never()).punishmentModified(any(), any());
    }

    @Test
    void aConfirmedStaffOrEndedPunishmentCannotBeConfirmed() {
        Punishment confirmed = automated();
        confirmed.getModifications().add(change("m-1", PunishmentModificationType.AUTOMATED_CONFIRMED.name(), NOW, null));
        Punishment pardoned = automated();
        pardoned.getModifications().add(change("m-2", PunishmentModificationType.MANUAL_PARDON.name(), NOW, null));

        for (Punishment refused : List.of(confirmed, pardoned, draft(ID, BAN, null, NOW, null))) {
            harness.store(refused);
            assertThatThrownBy(() -> harness.mutations.confirmAutomated(server, PLAYER_UUID, ID, STAFF, null))
                .isInstanceOfSatisfying(ConflictException.class, conflict ->
                    assertThat(conflict.getMachineCode()).isEqualTo(PunishmentMutationService.NOT_AWAITING_CONFIRMATION));
        }
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        assertThat(harness.published).isEmpty();
    }

    @Test
    void aPanelPardonOfAnAutomatedPunishmentPublishesAPardonDecision() {
        Punishment automated = automated();
        harness.store(automated);

        harness.mutations.addModification(server, PLAYER_UUID, ID,
            new AddModificationRequest(PunishmentModificationType.MANUAL_PARDON, "Moderator", "staff-1", null, "false positive", null),
            PunishmentShortening.grantedBy(() -> permission -> true));

        assertThat(harness.published).containsExactly(decided(JudgementOutcome.PARDONED));
    }

    @Test
    void anInGamePardonOfAnAutomatedPunishmentPublishesAPardonDecision() {
        Punishment automated = automated();
        harness.store(automated);

        harness.lifecycle.pardonPunishment(server, ID, "Moderator", "staff-1", "false positive", null);

        assertThat(harness.published).containsExactly(decided(JudgementOutcome.PARDONED));
    }

    @Test
    void aRollbackOfAnAutomatedPunishmentPublishesARollbackDecision() {
        harness.store(automated());

        harness.lifecycle.rollbackPunishment(server, ID, STAFF, "wrong player");

        assertThat(harness.published).containsExactly(decided(JudgementOutcome.ROLLED_BACK));
    }

    @Test
    void aRollbackOfAStaffPunishmentIsNotADecision() {
        harness.store(draft(ID, BAN, 86_400_000L, NOW, null));

        harness.lifecycle.rollbackPunishment(server, ID, STAFF, "wrong player");

        assertThat(harness.published).isEmpty();
    }

    @Test
    void aDurationChangeIsNotADecision() {
        harness.store(automated());

        harness.mutations.addModification(server, PLAYER_UUID, ID,
            new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Moderator", "staff-1", 1_000L, "shorter", null),
            PunishmentShortening.grantedBy(() -> permission -> true));

        assertThat(harness.published).isEmpty();
    }

    private static AutomatedJudgementDecided decided(JudgementOutcome outcome) {
        return new AutomatedJudgementDecided(ID, null, outcome, "staff-1", null, NOW);
    }

    private static Punishment automated() {
        Punishment punishment = draft(ID, BAN, 86_400_000L, NOW, null);
        punishment.setIssuerName("AI Moderator");
        punishment.setIssuerKind(PunishmentIssuerKind.AUTOMATED);
        return punishment;
    }
}
