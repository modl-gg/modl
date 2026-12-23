package gg.modl.backend.livemoderation.rules;

import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveRulesProtos;
import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleProblem;
import gg.modl.chat.rules.RuleSetCompiler;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

@Component
public class LiveRuleCompiler {
    private final AtomicReference<CompiledRules> latest = new AtomicReference<>();

    public CompiledRules compiled(LiveRuleDocument document) {
        CompiledRules cached = latest.get();
        if (cached != null && cached.document().equals(document)) {
            return cached;
        }
        CompiledRules fresh = compile(document);
        latest.set(fresh);
        return fresh;
    }

    public CompiledRules compile(LiveRuleDocument document) {
        try {
            return new CompiledRules(document, RuleSetCompiler.compile(LiveRulesProtos.toProto(document)));
        } catch (InvalidRuleSetException invalid) {
            RuleProblem first = invalid.problems().getFirst();
            throw LiveModerationFailures.ruleInvalid(first.toString(), first.detail());
        }
    }
}
