package gg.modl.chat.rules;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleLimitsProtoTest {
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

    private static FieldRules rules(Descriptor message, String field) {
        return message.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
