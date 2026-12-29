package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.LifecycleHarness.NOW;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_ID;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_UUID;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CONFIGURED;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.SINGLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class AiPunishmentDurationCapTest {
    private static final long DAY = Duration.ofDays(1).toMillis();

    private final LifecycleHarness harness = new LifecycleHarness();
    private final Server server = TestServers.server("server", "admin@example.com");

    @Test
    void aDerivedLengthBelowTheCapIsKept() {
        givenPriorOffenses(1);

        harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID,
            request(CONFIGURED, null), PunishmentDurationCap.atMost(Duration.ofDays(10)));

        assertThat(harness.inserted().data().duration()).isEqualTo(6 * DAY);
    }

    @Test
    void aDerivedLengthAboveTheCapIsShortenedToTheCap() {
        givenPriorOffenses(1);

        harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID,
            request(CONFIGURED, null), PunishmentDurationCap.atMost(Duration.ofDays(2)));

        assertThat(harness.inserted().data().duration()).isEqualTo(2 * DAY);
    }

    @Test
    void aPermanentLengthBecomesTheCap() {
        givenPriorOffenses(3);

        harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID,
            request(SINGLE, "single"), PunishmentDurationCap.atMost(Duration.ofMinutes(15)));

        assertThat(harness.inserted().data().duration()).isEqualTo(Duration.ofMinutes(15).toMillis());
    }

    @Test
    void withoutACapTheDerivedLengthStands() {
        givenPriorOffenses(1);

        harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID, request(CONFIGURED, null), PunishmentDurationCap.NONE);

        assertThat(harness.inserted().data().duration()).isEqualTo(6 * DAY);
    }

    @Test
    void aCapMustBePositive() {
        assertThatThrownBy(() -> PunishmentDurationCap.atMost(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    private static CreatePunishmentRequest request(int ordinal, @Nullable String severity) {
        return new CreatePunishmentRequest("AI Moderator", null, PunishmentIssuerKind.AUTOMATED, ordinal, null, null, null, severity, null, null,
            "Rule broken", null);
    }

    private void givenPriorOffenses(int count) {
        List<Punishment> history = IntStream.range(0, count)
            .mapToObj(index -> draft("PRIOR" + index, SINGLE, DAY, NOW.minus(Duration.ofDays(10)), null))
            .toList();
        when(harness.punishments.findByPlayer(PLAYER_ID)).thenReturn(history);
    }
}
