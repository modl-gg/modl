package gg.modl.backend.livemoderation.rules;

import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.chat.rules.SpeakerContext;
import java.time.Clock;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class LiveRuleTester {
    private final LiveModerationSettingsStore settings;
    private final LiveRuleCompiler compiler;
    private final Clock clock;

    public LiveRuleTester(LiveModerationSettingsStore settings, LiveRuleCompiler compiler, Clock clock) {
        this.settings = settings;
        this.compiler = compiler;
        this.clock = clock;
    }

    public RuleVerdict test(String text, @Nullable LiveRuleDocument draft) {
        CompiledRules rules = draft == null ? compiler.compiled(settings.current().rules()) : compiler.compile(draft);
        return rules.engine().evaluate(SpeakerContext.withoutHistory(clock.millis()), text);
    }

    public CompiledRules current() {
        return compiler.compiled(settings.current().rules());
    }
}
