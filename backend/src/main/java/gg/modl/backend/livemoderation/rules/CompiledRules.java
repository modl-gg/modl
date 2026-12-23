package gg.modl.backend.livemoderation.rules;

import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.RuleAction;
import gg.modl.chat.rules.RuleKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public record CompiledRules(LiveRuleDocument document, ChatRuleEngine engine) {
    public String revision() {
        return engine.fingerprint();
    }

    public List<ResolvedHit> resolve(Collection<String> loggedIds) {
        List<ResolvedHit> resolved = new ArrayList<>(loggedIds.size());
        for (String loggedId : loggedIds) {
            resolve(loggedId).ifPresent(resolved::add);
        }
        return List.copyOf(resolved);
    }

    private Optional<ResolvedHit> resolve(String loggedId) {
        int separator = loggedId.indexOf(':');
        if (separator <= 0) {
            return Optional.empty();
        }
        String prefix = loggedId.substring(0, separator);
        String id = loggedId.substring(separator + 1);
        if (RuleKind.TERM.prefix().equals(prefix)) {
            return document.termLists().stream()
                .filter(list -> list.id().equals(id))
                .findFirst()
                .map(list -> new ResolvedHit(RuleKind.TERM, id, list.action(), list.outcomeTarget()));
        }
        if (RuleKind.REGEX.prefix().equals(prefix)) {
            return document.regexRules().stream()
                .filter(rule -> rule.id().equals(id))
                .findFirst()
                .map(rule -> new ResolvedHit(RuleKind.REGEX, id, rule.action(), rule.outcomeTarget()));
        }
        if (RuleKind.HEURISTIC.prefix().equals(prefix)) {
            return Optional.of(new ResolvedHit(RuleKind.HEURISTIC, id, RuleAction.FLAG, null));
        }
        return Optional.empty();
    }
}
