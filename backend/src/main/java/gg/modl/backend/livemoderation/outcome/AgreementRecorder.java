package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.decision.AiSuggestionDecided;
import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.LiveOutcomeRepository;
import gg.modl.backend.livemoderation.repository.LiveOutcomeRow;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class AgreementRecorder {
    private final AutomodEpisodeRepository episodes;
    private final LiveOutcomeRepository outcomes;
    private final DemotionWatcher demotions;
    private final IssuerNameResolver issuerNames;
    private final InstanceContext instanceContext;
    private final UnitOfWork unitOfWork;
    private final Sequencer sequencer;

    public AgreementRecorder(AutomodEpisodeRepository episodes, LiveOutcomeRepository outcomes, DemotionWatcher demotions,
                             IssuerNameResolver issuerNames, InstanceContext instanceContext, UnitOfWork unitOfWork, Sequencer sequencer) {
        this.episodes = episodes;
        this.outcomes = outcomes;
        this.demotions = demotions;
        this.issuerNames = issuerNames;
        this.instanceContext = instanceContext;
        this.unitOfWork = unitOfWork;
        this.sequencer = sequencer;
    }

    public boolean decideInUnit(AutomodEpisodeRow episode, boolean agreed, @Nullable String decidedBy, Instant at,
                                @Nullable String punishmentId) {
        EpisodeDecision decision = agreed ? EpisodeDecision.AGREED : EpisodeDecision.DISAGREED;
        if (!episodes.decide(episode.id(), decision, decidedBy, at, punishmentId)) {
            return false;
        }
        outcomes.insert(new LiveOutcomeRow(sequencer.next(), episode.outcomeTarget(), episode.id(), agreed, episode.fingerprint(), at));
        String target = episode.outcomeTarget();
        unitOfWork.afterCommit(() -> demotions.outcomeRecorded(target));
        return true;
    }

    @EventListener
    public void suggestionDecided(AiSuggestionDecided decided) {
        String punishmentId = decided.punishmentId();
        if (punishmentId == null) {
            return;
        }
        String decidedBy = issuerNames.resolve(decided.decidedByStaffId(), decided.decidedByName(), instanceContext.instance());
        unitOfWork.write(() -> {
            episodes.findByPunishment(punishmentId)
                .filter(episode -> episode.decision() == EpisodeDecision.PENDING)
                .ifPresent(episode -> decideInUnit(episode, decided.decision().agrees(), decidedBy, decided.decidedAt(), null));
            return null;
        });
    }
}
