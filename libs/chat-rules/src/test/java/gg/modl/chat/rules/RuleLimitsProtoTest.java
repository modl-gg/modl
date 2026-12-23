package gg.modl.chat.rules;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.re2j.Pattern;
import gg.modl.proto.modl.v1.ChatLogEntry;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleLimitsProtoTest {
    private static final String RULE_ID_CHARACTERS = "aZ9_-";

    @Test
    void theCompilerAdmitsWhatTheWireRulesAdmit() {
        assertEquals(RuleLimits.MAX_TERM_LISTS, rules(LiveRules.getDescriptor(), "term_lists").getRepeated().getMaxItems());
        assertEquals(RuleLimits.MAX_ALLOW_TERMS, rules(LiveRules.getDescriptor(), "allow_terms").getRepeated().getMaxItems());
        assertEquals(RuleLimits.MAX_TERM_LENGTH, rules(LiveRules.getDescriptor(), "allow_terms").getRepeated().getItems().getString().getMaxLen());
        assertEquals(RuleLimits.MAX_REGEX_RULES, rules(LiveRules.getDescriptor(), "regex_rules").getRepeated().getMaxItems());
        assertEquals(RuleLimits.MAX_TERM_LENGTH, rules(LiveTermList.getDescriptor(), "terms").getRepeated().getItems().getString().getMaxLen());
        assertEquals(RuleLimits.MAX_OUTCOME_TARGET_LENGTH, rules(LiveTermList.getDescriptor(), "outcome_target").getString().getMaxLen());
        assertEquals(RuleLimits.RULE_ID_PATTERN, rules(LiveTermList.getDescriptor(), "id").getString().getPattern());
        assertEquals(RuleLimits.MAX_PATTERN_LENGTH, rules(LiveRegexRule.getDescriptor(), "pattern").getString().getMaxLen());
        assertEquals(RuleLimits.MAX_OUTCOME_TARGET_LENGTH, rules(LiveRegexRule.getDescriptor(), "outcome_target").getString().getMaxLen());
        assertEquals(RuleLimits.RULE_ID_PATTERN, rules(LiveRegexRule.getDescriptor(), "id").getString().getPattern());
        assertEquals(RuleLimits.MAX_ALLOWED_HOSTS, rules(LiveHeuristics.getDescriptor(), "link_allowlist").getRepeated().getMaxItems());
        assertEquals(RuleLimits.MAX_HOST_LENGTH, rules(LiveHeuristics.getDescriptor(), "link_allowlist").getRepeated().getItems().getString().getMaxLen());
    }

    @Test
    void theLibraryOnlyTotalsAreStricterThanTheWire() {
        long wireTerms = rules(LiveRules.getDescriptor(), "term_lists").getRepeated().getMaxItems()
                * rules(LiveTermList.getDescriptor(), "terms").getRepeated().getMaxItems();

        assertTrue(RuleLimits.MAX_TERMS < wireTerms);
        assertTrue(RuleLimits.MAX_UNFILTERED_REGEX_RULES < RuleLimits.MAX_REGEX_RULES);
        assertTrue(RuleLimits.MAX_PROGRAM_SIZE < RuleLimits.MAX_TOTAL_PROGRAM_SIZE);
    }

    @Test
    void loggedHitsFitTheChatLogWire() {
        FieldRules ruleHits = rules(ChatLogEntry.getDescriptor(), "rule_hits");
        Pattern wireId = Pattern.compile(ruleHits.getRepeated().getItems().getString().getPattern());
        String longestId = longestRuleId();

        assertEquals(RuleVerdict.MAX_LOGGED_HITS, ruleHits.getRepeated().getMaxItems());
        for (RuleKind kind : RuleKind.values()) {
            String id = new RuleHit(kind, longestId, RuleAction.FLAG, null).loggedId();
            assertTrue(wireId.matcher(id).find(), id);
        }
        for (Heuristic heuristic : Heuristic.values()) {
            String id = new RuleHit(RuleKind.HEURISTIC, heuristic.id(), RuleAction.FLAG, null).loggedId();
            assertTrue(wireId.matcher(id).find(), id);
        }
    }

    private static String longestRuleId() {
        Pattern ruleId = Pattern.compile(RuleLimits.RULE_ID_PATTERN);
        StringBuilder id = new StringBuilder();
        while (ruleId.matcher(id.toString() + RULE_ID_CHARACTERS.charAt(id.length() % RULE_ID_CHARACTERS.length())).matches()) {
            id.append(RULE_ID_CHARACTERS.charAt(id.length() % RULE_ID_CHARACTERS.length()));
        }
        assertTrue(id.length() > 0);
        return id.toString();
    }

    private static FieldRules rules(Descriptor message, String field) {
        return message.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
