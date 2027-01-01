package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.settings.StaffNoteSettings;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StaffNoteRulesTest {
    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-31T12:00:00Z"));
    private final StaffNoteRules rules = new StaffNoteRules(StaffNotes.settings(new StaffNoteSettings(2, 5)), clock);

    @Test
    void eachStaffMemberHasTheirOwnRollingMinute() {
        rules.countAgainstLimit(server, "helper");
        clock.advance(Duration.ofSeconds(40));
        rules.countAgainstLimit(server, "helper");

        assertThatThrownBy(() -> rules.countAgainstLimit(server, "helper"))
            .isInstanceOfSatisfying(TooManyRequestsException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffNoteRules.LIMIT_REACHED));
        assertThatCode(() -> rules.countAgainstLimit(server, "other")).doesNotThrowAnyException();
        clock.advance(Duration.ofSeconds(20));
        assertThatCode(() -> rules.countAgainstLimit(server, "helper")).doesNotThrowAnyException();
        assertThatThrownBy(() -> rules.countAgainstLimit(server, "helper")).isInstanceOf(TooManyRequestsException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n\t", "\u00A0\u2003", "\u200B\u2060 "})
    void aTextNobodyCanSeeIsRefused(String text) {
        assertThatThrownBy(() -> rules.requireText(text))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(StaffNoteRules.TEXT_REQUIRED));
    }

    @Test
    void anyVisibleCharacterIsEnough() {
        assertThatCode(() -> rules.requireText(" \u8B66 ")).doesNotThrowAnyException();
    }
}
