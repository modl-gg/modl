package gg.modl.backend.transcription.job;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.livemoderation.rules.LiveRuleTester;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleKind;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpeakerContext;
import java.time.Clock;
import java.util.ArrayList;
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
    private final AiScopeResolver scopes;
    private final Clock clock;

    public List<String> hints(TranscriptionConnection connection, Collection<String> speakerNames, String serverName) {
        List<String> names = new ArrayList<>();
        if (staysOnTheOwnNetwork(connection)) {
            names.addAll(speakerNames);
            names.add(serverName);
        }
        return TranscriptionHints.of(names, settings.settings().hintTerms(), ruleTerm());
    }

    private boolean staysOnTheOwnNetwork(TranscriptionConnection connection) {
        return scopes.resolve(connection.baseUrl()).filter(AiResolvedScope.LOCAL::equals).isPresent();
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
