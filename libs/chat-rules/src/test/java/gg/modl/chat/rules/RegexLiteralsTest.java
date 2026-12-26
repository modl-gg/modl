package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import gg.modl.chat.text.TextNormalizer;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;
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
            "a{2,}", "^$", "foo|.*", "ab{", "Discord", "ab+c", "(ab){2}x", "(?P<name>no)thing", "a[bc]d", "x(?i)yz|w", "t[\\]x]+st",
            "(?s)ki.l", "\\bgg\\b", "(ab|a)(c|bc)", "(?-i:ab)(?i)cd", "re{0,1}d", "z{0}zz", "FREE [A-Z]+", "\u212Aill",
            "\u304c\u304b", "(\u304c|\u3070)\u304b", "\u30ac\u30a4", "\u0915\u093c\u093e", "\u0929\u093e", "\u0915\u094d\u0937",
            "(?i)\u0414\u0420\u0423\u0413", "\u0434\u0440?\u0443", "\u0e2a\u0e34", "\u304b\u304b",
            "x\\Qab\\E?y", "xa\\Q\\E?y", "x\\Qa\\E?y", "\\Qab\\E+c", "\ud55c\uad6d");
    private static final List<String> ALPHABETS = Arrays.asList("abcdefghiklnorstuwxyz .!-[]",
            "\u304b\u304c\u306f\u3070\u3099\u309a\uff76\uff9e\u30ab\u30a4 \u0915\u0928\u0937\u093c\u093e\u094d\u0958"
                    + "\u0414\u0434\u0420\u0440\u0423\u0443\u0413\u0433\u0e2a\u0e34\u0301\u0334");
    private static final int RANDOM_TEXTS = 4_000;
    private static final int MAX_TEXT_LENGTH = 24;

    @Test
    void requiredTextIsTakenFromThePattern() {
        assertEquals(Collections.singletonList("join my server"), atoms("join my server"));
        assertEquals(Arrays.asList("sell account", "sell accounts", "sell alt", "sell alts", "selling account", "selling accounts",
                "selling alt", "selling alts"), atoms("\\bsell(ing)? (accounts?|alts?)\\b"));
        assertEquals(Collections.singletonList("ranks"), atoms("(?i)FREE\\s+ranks"));
        assertEquals(Collections.singletonList("abcdef"), atoms("(?i:ABC)def"));
        assertEquals(Collections.singletonList("a.b"), atoms("\\Qa.b\\E"));
        assertEquals(Collections.singletonList("xay"), atoms("x\\x{41}y"));
        assertEquals(Collections.singletonList("discord"), atoms("Discord"));
        assertEquals(Collections.singletonList("kill"), atoms("\u212Aill"));
        assertEquals(Collections.singletonList("\u0434\u0440\u0443\u0433"), atoms("\u0414\u0420\u0423\u0413"));
        assertEquals(Arrays.asList("color", "colour"), atoms("colou?r"));
        assertEquals(Arrays.asList("abc", "abd", "abdc"), atoms("ab(c|dc?|d)"));
    }

    @Test
    void patternsWithoutRequiredTextRunOnEveryMessage() {
        for (String pattern : Arrays.asList("[a-z]+\\d{3}", "a{2,}", "^$", "foo|.*", "ab{", "\\d+", "(a+)+b", "x*", "\\w+@\\w+",
                "x\\Qab\\E?y", "xa\\Q\\E?y", "\\Qab\\E{0,3}", "\u1100\u1161")) {
            assertEquals(Collections.emptyList(), atoms(pattern), pattern);
        }
    }

    @Test
    void aMessageThatMatchesAlwaysContainsARequiredAtom() {
        List<String> texts = randomTexts(new Random(7));
        texts.addAll(Arrays.asList("join Discord", "FREE RANKS", "kill", "sell alts", "free  ranks", "abcdef", "a.b", "colour", "abab x", "nothing", "t]x]st", "kill", "gg",
                "xay", "xy", "ay", "abbc", "\u1112\u1161\u11ab\uad6d", "abc", "cd", "rd", "red", "zz", "cafe", "caf\u00e9", "\u304b\u3099\u304b", "\uff76\uff9e\u30a4", "\u0958\u093e",
                "\u0928\u093c\u093e", "\u0414\u0440\u0423\u0433", "\u0e2a\u0e34"));
        for (String pattern : PATTERNS) {
            Pattern compiled = RegexRule.compile(pattern);
            List<String> atoms = atoms(pattern);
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
            boolean filtered = !atoms(pattern).isEmpty();
            if (filtered || unfiltered++ < RuleLimits.MAX_UNFILTERED_REGEX_RULES) {
                patterns.add(pattern);
            }
        }
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int i = 0; i < patterns.size(); i++) {
            rules.addRegexRules(regex("rule" + i, patterns.get(i), LiveRuleAction.LIVE_RULE_ACTION_FLAG));
        }
        ChatRuleEngine engine = compile(rules.build());
        for (String message : randomTexts(new Random(11))) {
            String folded = TextNormalizer.fold(message);
            List<String> expected = new ArrayList<>();
            for (int rule = 0; rule < patterns.size(); rule++) {
                if (RegexRule.compile(patterns.get(rule)).matcher(folded).find()) {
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

    @ParameterizedTest
    @CsvSource({"caf\u00e9, 233", "(?i)CAF\u00c9, 201", "(?-i)x\\x{41}y, 65", "\uff47old, 65351", "\ufb01re, 64257", "a\\tb, 9",
            "(?:e|\u00e8)t\u00e9, 232", "cafe\u0301, 769", "\u0645\u064e\u0631\u062d\u0628\u0627, 1614",
            "\u05e9\u05b8\u05dc\u05d5\u05b9\u05dd, 1464", "\u3099x, 12441", "(\u304b)\u3099, 12441", "\u3070\u0334\u304b, 820",
            "\u0915\u0301, 769", "\u304b\u3099, 12441", "\u306f\u309a, 12442", "\u0928\u093c, 2364",
            "\u1100\u1161, 4449", "\uac00\u11a8, 4520"})
    void literalsThatFoldingAlwaysChangesAreRefused(String pattern, int codePoint) {
        assertEquals(OptionalInt.of(codePoint), RegexLiterals.of(pattern).unmatchableCodePoint(), pattern);

        InvalidRuleSetException refused = assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(LiveRules.newBuilder()
                .addRegexRules(regex("plain", "buy gold", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .addRegexRules(regex("folded", pattern, LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .build()));

        assertEquals(1, refused.problems().size());
        RuleProblem problem = refused.problems().get(0);
        assertEquals(RuleProblem.Reason.UNMATCHABLE_LITERAL, problem.reason());
        assertEquals(1, problem.index());
        assertEquals(codePoint, problem.codePoint());
    }

    @Test
    void literalsThatFoldingKeepsAreAccepted() {
        for (String pattern : Arrays.asList("Discord", "(?i)\u0414\u0420\u0423\u0413", "\u212Aill", "\\p{Lu}x", "\u0434\u0440\u0443\u0433",
                "\u304c", "\u0929", "\u0915\u093c\u093e", "\u0e2a\u0e27\u0e31\u0e2a")) {
            assertEquals(OptionalInt.empty(), RegexLiterals.of(pattern).unmatchableCodePoint(), pattern);
        }
    }

    @Test
    void patternsIgnoreCase() {
        ChatRuleEngine engine = compile(LiveRules.newBuilder()
                .addRegexRules(regex("discord", "Discord", LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .addRegexRules(regex("friend", "\u0414\u0420\u0423\u0413", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .build());

        assertEquals(RuleAction.BLOCK, evaluate(engine, "join Discord now").action());
        assertEquals(RuleAction.BLOCK, evaluate(engine, "join DISCORD now").action());
        assertEquals(RuleAction.FLAG, evaluate(engine, "\u043f\u0440\u0438\u0432\u0435\u0442 \u0414\u0440\u0443\u0433").action());
        assertEquals(RuleAction.NONE, evaluate(engine, "join the server now").action());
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

    private static List<String> randomTexts(Random random) {
        List<String> texts = new ArrayList<>();
        for (String alphabet : ALPHABETS) {
            for (int i = 0; i < RANDOM_TEXTS; i++) {
                StringBuilder text = new StringBuilder();
                for (int j = random.nextInt(MAX_TEXT_LENGTH); j > 0; j--) {
                    text.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                texts.add(text.toString());
            }
        }
        return texts;
    }

    private static List<String> atoms(String pattern) {
        return RegexLiterals.of(pattern).requiredAtoms();
    }
}
