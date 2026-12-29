package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.repository.PunishmentStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class LinkedBanExemptionsTest {
    private static final String PARENT_ID = "PARENTID";
    private static final long DAY = Duration.ofDays(1).toMillis();
    private static final Instant LATER = NOW.plus(Duration.ofDays(3));

    @Test
    void aLinkedBanInForceExemptsItsParent() {
        assertThat(exempts(NOW.plusMillis(DAY / 2))).isTrue();
    }

    @Test
    void aLinkedBanThatRanOutByItselfIsIssuedAgain() {
        assertThat(exempts(LATER)).isFalse();
    }

    @Test
    void aLengthChosenByStaffOrTheConsoleStands() {
        assertThat(exempts(LATER, durationChange("Mod", "staff-1"))).isTrue();
        assertThat(exempts(LATER, durationChange("Console", null))).isTrue();
    }

    @Test
    void aLengthThatAnAppealDecidedStands() {
        assertThat(exempts(LATER, change(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Mod", "staff-1"))).isTrue();
    }

    @Test
    void aLaterCascadeFromTheParentReplacesTheChoiceOfStaff() {
        PunishmentModification cascade = durationChange(PunishmentEntries.SYSTEM_ISSUER, null);
        assertThat(exempts(LATER, durationChange("Mod", "staff-1"), cascade)).isFalse();
        assertThat(exempts(LATER, cascade, durationChange("Mod", "staff-1"))).isTrue();
    }

    private static boolean exempts(Instant now, PunishmentModification... modifications) {
        Punishment linkedBan = PunishmentStore.draft("LINKEDID", Punishment.LINKED_BAN_TYPE_ORDINAL, DAY, NOW, null);
        linkedBan.data().setLinkedBanId(PARENT_ID);
        linkedBan.getModifications().addAll(List.of(modifications));
        return LinkedBanExemptions.of(List.of(linkedBan), PunishmentStore.calculatorAt(now)).covers(PARENT_ID);
    }

    private static PunishmentModification durationChange(String issuerName, @Nullable String issuerId) {
        return change(PunishmentModificationType.MANUAL_DURATION_CHANGE, issuerName, issuerId);
    }

    private static PunishmentModification change(PunishmentModificationType type, String issuerName, @Nullable String issuerId) {
        return new PunishmentModification("CHANGE01", type.name(), NOW, issuerName, issuerId, "", DAY, null, null);
    }
}
