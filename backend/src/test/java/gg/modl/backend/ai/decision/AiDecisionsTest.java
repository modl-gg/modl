package gg.modl.backend.ai.decision;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.punishment.service.AutomatedJudgementDecided;
import gg.modl.backend.punishment.service.JudgementOutcome;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiDecisionsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Instant DECIDED = Instant.parse("2026-12-01T11:00:00Z");

    private final UnitOfWork units = new ImmediateUnitOfWork();
    private final List<Object> published = new ArrayList<>();
    private final AiDecisions decisions = new AiDecisions(units, published::add, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aTicketDecisionIsPublishedOnlyAfterCommitWithTheStaffId() {
        units.write(() -> {
            decisions.suggestionDecided("CHAT-1", "P-1", AiDecision.APPLIED, PunishmentIssuer.staff("Moderator", "staff-1"));
            assertThat(published).isEmpty();
        });

        assertThat(published).containsExactly(new AiSuggestionDecided("CHAT-1", "P-1", AiDecision.APPLIED, "staff-1", null, NOW));
    }

    @Test
    void aDeciderWithoutAStaffIdKeepsADisplayNameAndNeverAnEmail() {
        units.write(() -> {
            decisions.suggestionDecided("CHAT-1", null, AiDecision.DISMISSED, PunishmentIssuer.staff("mod@example.com", null));
            decisions.suggestionDecided("CHAT-2", null, AiDecision.DISMISSED, PunishmentIssuer.staff("Console", null));
        });

        assertThat(published).extracting(decided -> ((AiSuggestionDecided) decided).decidedByName())
            .containsExactly("Unknown Staff", "Console");
    }

    @Test
    void eachJudgementOutcomeBecomesOneDecision() {
        for (JudgementOutcome outcome : JudgementOutcome.values()) {
            decisions.judgementDecided(new AutomatedJudgementDecided("P-1", "CHAT-7", outcome, "staff-1", null, DECIDED));
        }

        assertThat(published).containsExactly(
            new AiSuggestionDecided("CHAT-7", "P-1", AiDecision.CONFIRMED, "staff-1", null, DECIDED),
            new AiSuggestionDecided("CHAT-7", "P-1", AiDecision.PARDONED, "staff-1", null, DECIDED),
            new AiSuggestionDecided("CHAT-7", "P-1", AiDecision.ROLLED_BACK, "staff-1", null, DECIDED));
    }

    @Test
    void agreementFollowsTheDecision() {
        assertThat(AiDecision.APPLIED.agrees()).isTrue();
        assertThat(AiDecision.CONFIRMED.agrees()).isTrue();
        assertThat(AiDecision.DISMISSED.agrees()).isFalse();
        assertThat(AiDecision.PARDONED.agrees()).isFalse();
        assertThat(AiDecision.ROLLED_BACK.agrees()).isFalse();
    }
}
