package gg.modl.backend.ai.decision;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class AiDecisionsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final List<Runnable> afterCommit = new ArrayList<>();
    private final List<Object> published = new ArrayList<>();
    private final AiDecisions decisions = new AiDecisions(new DeferringUnit(), published::add, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aDecisionIsPublishedOnlyAfterCommit() {
        decisions.suggestionDecided("CHAT-1", "P-1", AiDecision.APPLIED, "Moderator");

        assertThat(published).isEmpty();
        afterCommit.forEach(Runnable::run);
        assertThat(published).containsExactly(new AiSuggestionDecided("CHAT-1", "P-1", AiDecision.APPLIED, "Moderator", NOW));
    }

    @Test
    void anEmailNeverBecomesTheDecider() {
        decisions.suggestionDecided("CHAT-1", null, AiDecision.DISMISSED, "mod@example.com");
        afterCommit.forEach(Runnable::run);

        assertThat(((AiSuggestionDecided) published.getFirst()).decidedBy()).isEqualTo("Unknown Staff");
    }

    @Test
    void onlyAnAutomatedPunishmentAwaitingConfirmationProducesAJudgementDecision() {
        decisions.judgementDecided(punishment(PunishmentIssuerKind.AUTOMATED, List.of()), AiDecision.PARDONED, "Moderator");
        decisions.judgementDecided(punishment(PunishmentIssuerKind.STAFF, List.of()), AiDecision.PARDONED, "Moderator");
        decisions.judgementDecided(punishment(PunishmentIssuerKind.AUTOMATED, List.of(PunishmentModificationType.AUTOMATED_CONFIRMED)),
            AiDecision.PARDONED, "Moderator");
        decisions.judgementDecided(punishment(PunishmentIssuerKind.AUTOMATED, List.of(PunishmentModificationType.MANUAL_PARDON)),
            AiDecision.PARDONED, "Moderator");
        afterCommit.forEach(Runnable::run);

        assertThat(published).containsExactly(new AiSuggestionDecided("CHAT-7", "P-1", AiDecision.PARDONED, "Moderator", NOW));
    }

    @Test
    void agreementFollowsTheDecision() {
        assertThat(AiDecision.APPLIED.agrees()).isTrue();
        assertThat(AiDecision.CONFIRMED.agrees()).isTrue();
        assertThat(AiDecision.DISMISSED.agrees()).isFalse();
        assertThat(AiDecision.PARDONED.agrees()).isFalse();
    }

    private static Punishment punishment(PunishmentIssuerKind issuerKind, List<PunishmentModificationType> modifications) {
        List<PunishmentModification> applied = new ArrayList<>();
        modifications.forEach(type -> applied.add(new PunishmentModification("m", type.name(), NOW, "Staff", null, "", null, null, null)));
        return new Punishment("P-1", 6, "AI Moderator", null, issuerKind, NOW, NOW, applied, new ArrayList<>(), new ArrayList<>(),
            new ArrayList<>(List.of("CHAT-7")), new HashMap<>());
    }

    private final class DeferringUnit implements UnitOfWork {
        @Override
        public <T> T write(Supplier<T> unit) {
            return unit.get();
        }

        @Override
        public void write(Runnable unit) {
            unit.run();
        }

        @Override
        public <T> T read(Supplier<T> unit) {
            return unit.get();
        }

        @Override
        public <T> T report(Supplier<T> unit) {
            return unit.get();
        }

        @Override
        public void afterCommit(Runnable effect) {
            afterCommit.add(effect);
        }
    }
}
