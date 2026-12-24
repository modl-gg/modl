package gg.modl.backend.livemoderation.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument.Heuristic;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument.Heuristics;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument.RegexRule;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument.TermList;
import gg.modl.chat.rules.MatchMode;
import gg.modl.chat.rules.RuleAction;
import java.util.List;
import org.junit.jupiter.api.Test;

class LiveRuleCompilerTest {
    private static final Heuristics DEFAULTS = Heuristics.DEFAULTS;

    private final LiveRuleCompiler compiler = new LiveRuleCompiler();

    @Test
    void anInvalidPatternIsNamedByItsPosition() {
        FieldValidationException refused = refusal(rules(List.of(), List.of(),
            List.of(regex("good", "badword"), regex("broken", "bad(word")), DEFAULTS));

        FieldProblem problem = refused.problems().getFirst();
        assertThat(refused.getMachineCode()).isEqualTo(LiveModerationFailures.LIVE_RULE_INVALID);
        assertThat(problem.field()).isEqualTo("rules.regex_rules[1]");
        assertThat(problem.code()).isEqualTo("INVALID_PATTERN");
        assertThat(refused.userMessage()).isEqualTo("Live moderation rule rules.regex_rules[1] is invalid: " + problem.message());
    }

    @Test
    void anInvalidTermIsNamedByItsListAndPosition() {
        TermList first = terms("first", "slur");
        TermList second = terms("second", "slur", "!!!");

        assertThat(fieldOf(rules(List.of(first, second), List.of(), List.of(), DEFAULTS))).isEqualTo("rules.term_lists[1].terms[1]");
        assertThat(fieldOf(rules(List.of(first, terms("first", "other")), List.of(), List.of(), DEFAULTS))).isEqualTo("rules.term_lists[1]");
        assertThat(fieldOf(rules(List.of(), List.of("fine", "!!!"), List.of(), DEFAULTS))).isEqualTo("rules.allow_terms[1]");
    }

    @Test
    void anInvalidHeuristicIsNamedByItsField() {
        Heuristic tooFast = new Heuristic(RuleAction.FLAG, 1_000, 5);

        assertThat(fieldOf(rules(List.of(), List.of(), List.of(), new Heuristics(tooFast, DEFAULTS.repetition(), DEFAULTS.similarity(),
            DEFAULTS.caps(), DEFAULTS.links(), DEFAULTS.ipAddresses(), DEFAULTS.newAccounts(), List.of()))))
            .isEqualTo("rules.heuristics.message_rate");
        assertThat(fieldOf(rules(List.of(), List.of(), List.of(), new Heuristics(DEFAULTS.messageRate(), DEFAULTS.repetition(),
            DEFAULTS.similarity(), DEFAULTS.caps(), DEFAULTS.links(), DEFAULTS.ipAddresses(), DEFAULTS.newAccounts(), List.of("not a host")))))
            .isEqualTo("rules.heuristics.link_allowlist[0]");
    }

    private String fieldOf(LiveRuleDocument document) {
        return refusal(document).problems().getFirst().field();
    }

    private FieldValidationException refusal(LiveRuleDocument document) {
        return catchThrowableOfType(FieldValidationException.class, () -> compiler.compile(document));
    }

    private static LiveRuleDocument rules(List<TermList> lists, List<String> allowed, List<RegexRule> patterns, Heuristics heuristics) {
        return new LiveRuleDocument(lists, allowed, patterns, heuristics);
    }

    private static TermList terms(String id, String... terms) {
        return new TermList(id, MatchMode.WHOLE_WORD, RuleAction.FLAG, null, List.of(terms));
    }

    private static RegexRule regex(String id, String pattern) {
        return new RegexRule(id, pattern, RuleAction.FLAG, null);
    }
}
