package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import gg.modl.chat.text.TextNormalizer;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static gg.modl.chat.rules.TestRules.compile;
import static gg.modl.chat.rules.TestRules.evaluate;
import static gg.modl.chat.rules.TestRules.regex;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegexLiteralsTest {
    private static final List<String> PATTERNS = Arrays.asList("join my server", "\\bsell(ing)? (accounts?|alts?)\\b", "(?i)FREE\\s+ranks",
            "(?i:ABC)def", "\\Qa.b\\E", "x\\x{41}y", "colou?r", "(?:ab|cd)(?:ef|gh)", "free\\s*ranks?|cheap\\s+gold", "[a-z]+\\d{3}",
            "a{2,}", "^$", "foo|.*", "ab{", "(?i)caf\u00e9", "ab+c", "(ab){2}x", "(?P<name>no)thing", "a[bc]d", "x(?i)yz|w", "t[\\]x]+st",
            "(?s)ki.l", "\\bgg\\b", "(ab|a)(c|bc)", "(?-i:ab)(?i)cd", "re{0,1}d", "z{0}zz");
    private static final String ALPHABET = "abcdefghiklnorstuwxyz .!-[]";
    private static final int RANDOM_TEXTS = 4_000;
    private static final int MAX_TEXT_LENGTH = 24;

    @Test
    void requiredTextIsTakenFromThePattern() {
        assertEquals(Collections.singletonList("join my server"), RegexLiterals.requiredAtoms("join my server"));
        assertEquals(Arrays.asList("sell account", "sell accounts", "sell alt", "sell alts", "selling account", "selling accounts",
                "selling alt", "selling alts"), RegexLiterals.requiredAtoms("\\bsell(ing)? (accounts?|alts?)\\b"));
        assertEquals(Collections.singletonList("ranks"), RegexLiterals.requiredAtoms("(?i)FREE\\s+ranks"));
        assertEquals(Collections.singletonList("abcdef"), RegexLiterals.requiredAtoms("(?i:ABC)def"));
        assertEquals(Collections.singletonList("a.b"), RegexLiterals.requiredAtoms("\\Qa.b\\E"));
        assertEquals(Collections.singletonList("xAy"), RegexLiterals.requiredAtoms("x\\x{41}y"));
        assertEquals(Arrays.asList("color", "colour"), RegexLiterals.requiredAtoms("colou?r"));
        assertEquals(Collections.singletonList("caf"), RegexLiterals.requiredAtoms("(?i)caf\u00e9"));
        assertEquals(Arrays.asList("abc", "abd", "abdc"), RegexLiterals.requiredAtoms("ab(c|dc?|d)"));
    }

    @Test
    void patternsWithoutRequiredTextRunOnEveryMessage() {
        for (String pattern : Arrays.asList("[a-z]+\\d{3}", "a{2,}", "^$", "foo|.*", "ab{", "\\d+", "(a+)+b", "x*", "\\w+@\\w+")) {
            assertEquals(Collections.emptyList(), RegexLiterals.requiredAtoms(pattern), pattern);
        }
    }

    @Test
    void aMessageThatMatchesAlwaysContainsARequiredAtom() {
        Random random = new Random(7);
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < RANDOM_TEXTS; i++) {
            StringBuilder text = new StringBuilder();
            int length = random.nextInt(MAX_TEXT_LENGTH);
            for (int j = 0; j < length; j++) {
                text.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            texts.add(text.toString());
        }
        texts.addAll(Arrays.asList("sell alts", "free  ranks", "abcdef", "a.b", "colour", "abab x", "nothing", "t]x]st", "kill", "gg",
                "abc", "cd", "rd", "red", "zz", "cafe", "caf\u00e9"));
        for (String pattern : PATTERNS) {
            Pattern compiled = Pattern.compile(pattern);
            List<String> atoms = RegexLiterals.requiredAtoms(pattern);
            if (atoms.isEmpty()) {
                continue;
            }
            for (String text : texts) {
                String folded = TextNormalizer.fold(text);
                if (compiled.matcher(folded).find()) {
                    assertTrue(atoms.stream().anyMatch(folded::contains), pattern + " matches \"" + folded + "\" without any of " + atoms);
                }
            }
        }
    }

    @Test
    void thePrefilterNeverChangesAVerdict() {
        List<String> patterns = new ArrayList<>();
        int unfiltered = 0;
        for (String pattern : PATTERNS) {
            boolean filtered = !RegexLiterals.requiredAtoms(pattern).isEmpty();
            if (filtered || unfiltered++ < RuleLimits.MAX_UNFILTERED_REGEX_RULES) {
                patterns.add(pattern);
            }
        }
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int i = 0; i < patterns.size(); i++) {
            rules.addRegexRules(regex("rule" + i, patterns.get(i), LiveRuleAction.LIVE_RULE_ACTION_FLAG));
        }
        ChatRuleEngine engine = compile(rules.build());
        Random random = new Random(11);
        for (int i = 0; i < RANDOM_TEXTS; i++) {
            StringBuilder text = new StringBuilder();
            for (int j = random.nextInt(MAX_TEXT_LENGTH); j > 0; j--) {
                text.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String message = text.toString();
            String folded = TextNormalizer.fold(message);
            List<String> expected = new ArrayList<>();
            for (int rule = 0; rule < patterns.size(); rule++) {
                if (Pattern.compile(patterns.get(rule)).matcher(folded).find()) {
                    expected.add("regex:rule" + rule);
                }
            }
            List<String> actual = new ArrayList<>();
            for (RuleHit hit : evaluate(engine, message).hits()) {
                actual.add(hit.loggedId());
            }
            assertEquals(expected, actual, message);
        }
    }

    @Test
    void onlyAFewPatternsMayGoWithoutRequiredText() {
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int i = 0; i <= RuleLimits.MAX_UNFILTERED_REGEX_RULES; i++) {
            rules.addRegexRules(regex("digits" + i, "\\d{" + (i + 1) + "}", LiveRuleAction.LIVE_RULE_ACTION_FLAG));
        }
        rules.addRegexRules(regex("filtered", "buy gold", LiveRuleAction.LIVE_RULE_ACTION_FLAG));

        InvalidRuleSetException refused = assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(rules.build()));

        assertEquals(1, refused.problems().size());
        assertEquals(RuleLimits.MAX_UNFILTERED_REGEX_RULES, refused.problems().get(0).index());
        assertEquals(RuleProblem.Reason.NEEDS_LITERAL, refused.problems().get(0).reason());
    }
}
