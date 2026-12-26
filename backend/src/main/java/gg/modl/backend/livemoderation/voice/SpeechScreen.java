package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.ingest.SignalSeverity;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.rules.ResolvedHit;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.ScreenItem;
import gg.modl.backend.livemoderation.screen.ScreenOutcome;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleHit;
import gg.modl.chat.rules.RuleKind;
import gg.modl.chat.rules.SpeakerContext;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpeechScreen {
    private static final Set<RuleKind> TEXT_RULES = EnumSet.of(RuleKind.TERM, RuleKind.REGEX);

    private final LiveRuleCompiler compiler;
    private final LiveScreening screening;
    private final Clock clock;

    List<SpokenFlag> flags(LiveModerationSettings settings, String playerId, List<TranscriptLine> lines) {
        if (lines.isEmpty()) {
            return List.of();
        }
        List<SpokenFlag> flags = new ArrayList<>(ruleFlags(settings, lines));
        ScreenOutcome outcome = screening.screen(List.of(new ScreenItem(playerId, lines.stream().map(TranscriptLine::text).toList())));
        outcome.of(playerId).flagged(settings.screen()).forEach(category -> flags.add(new SpokenFlag(lines.size() - 1,
            SignalSource.SCREENING, outcome.kind(), null, category.getKey(), category.getValue(),
            SignalSeverity.ofScreening(settings, outcome.kind(), category.getValue()))));
        return List.copyOf(flags);
    }

    private List<SpokenFlag> ruleFlags(LiveModerationSettings settings, List<TranscriptLine> lines) {
        ChatRuleEngine engine = compiler.compiled(settings.rules()).engine();
        List<SpokenFlag> flags = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            for (RuleHit hit : hits(engine, lines.get(index).text())) {
                int severity = new ResolvedHit(hit.kind(), hit.ruleId(), hit.action(), hit.outcomeTarget()).severity();
                if (TEXT_RULES.contains(hit.kind()) && severity >= SignalSeverity.FLAG) {
                    flags.add(new SpokenFlag(index, SignalSource.RULES, ScreeningKind.NONE, hit.outcomeTarget(), null, 1.0, severity));
                }
            }
        }
        return flags;
    }

    private Set<RuleHit> hits(ChatRuleEngine engine, String text) {
        Set<RuleHit> hits = new LinkedHashSet<>();
        SpokenWindows.of(text).forEach(window -> hits.addAll(engine.evaluate(SpeakerContext.withoutHistory(clock.millis()), window).hits()));
        return hits;
    }
}
