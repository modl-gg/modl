package gg.modl.backend.transcription.job;

import gg.modl.backend.livemoderation.rules.LiveRuleTester;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleKind;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpeakerContext;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptionHintSource {
    private final TranscriptionSettingsService settings;
    private final LiveRuleTester rules;
    private final Clock clock;

    public List<String> hints(Collection<String> speakerNames, String serverName) {
        return TranscriptionHints.of(speakerNames, serverName, settings.settings().hintTerms(), ruleTerm());
    }

    Predicate<String> ruleTerm() {
        ChatRuleEngine engine = rules.current().engine();
        SpeakerContext speaker = SpeakerContext.withoutHistory(clock.millis());
        return term -> matchesRule(engine.evaluate(speaker, term));
    }

    private static boolean matchesRule(RuleVerdict verdict) {
        return verdict.hits().stream().anyMatch(hit -> hit.kind() == RuleKind.TERM || hit.kind() == RuleKind.REGEX);
    }
}
