package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import gg.modl.chat.text.NormalizedText;
import gg.modl.chat.text.TextNormalizer;
import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

public final class RuleSetCompiler {
    private static final Pattern RULE_ID = Pattern.compile(RuleLimits.RULE_ID_PATTERN);

    private final List<RuleProblem> problems = new ArrayList<>();
    private int programSize;
    private int unfilteredRegexRules;

    private RuleSetCompiler() {
    }

    public static ChatRuleEngine compile(LiveRules rules) throws InvalidRuleSetException {
        RuleSetCompiler compiler = new RuleSetCompiler();
        List<TermListRule> termLists = compiler.termLists(rules);
        List<TermPattern> allowTerms = compiler.allowTerms(rules);
        RegexRules regexRules = new RegexRules(compiler.regexRules(rules));
        HeuristicRules heuristics = compiler.heuristics(rules.getHeuristics());
        if (!compiler.problems.isEmpty()) {
            throw new InvalidRuleSetException(compiler.problems);
        }
        return new ChatRuleEngine(termLists, allowTerms, regexRules, heuristics);
    }

    private List<TermListRule> termLists(LiveRules rules) {
        if (rules.getTermListsCount() > RuleLimits.MAX_TERM_LISTS) {
            problem(RuleProblem.Field.TERM_LIST, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY,
                    "there are " + rules.getTermListsCount() + " term lists, more than " + RuleLimits.MAX_TERM_LISTS);
            return Collections.emptyList();
        }
        int total = 0;
        Set<String> ids = new HashSet<>();
        List<TermListRule> compiled = new ArrayList<>();
        for (int index = 0; index < rules.getTermListsCount(); index++) {
            LiveTermList list = rules.getTermLists(index);
            total += list.getTermsCount();
            ruleId(RuleProblem.Field.TERM_LIST, index, list.getId(), ids);
            RuleAction action = action(RuleProblem.Field.TERM_LIST, index, list.getAction());
            MatchMode mode = matchMode(index, list);
            Set<TermPattern> terms = new LinkedHashSet<>();
            for (int term = 0; term < list.getTermsCount(); term++) {
                TermPattern normalized = term(RuleProblem.Field.TERM, index, term, list.getTerms(term));
                if (normalized != null) {
                    terms.add(normalized);
                }
            }
            String target = outcomeTarget(RuleProblem.Field.TERM_LIST, index, list.hasOutcomeTarget() ? list.getOutcomeTarget() : null);
            if (action != null && mode != null && action != RuleAction.NONE) {
                compiled.add(new TermListRule(list.getId(), mode, action, target, Collections.unmodifiableList(new ArrayList<>(terms))));
            }
        }
        if (total > RuleLimits.MAX_TERMS) {
            problem(RuleProblem.Field.TERM, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY,
                    "the term lists hold " + total + " terms, more than " + RuleLimits.MAX_TERMS);
        }
        return Collections.unmodifiableList(compiled);
    }

    private List<TermPattern> allowTerms(LiveRules rules) {
        if (rules.getAllowTermsCount() > RuleLimits.MAX_ALLOW_TERMS) {
            problem(RuleProblem.Field.ALLOW_TERM, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY,
                    "there are " + rules.getAllowTermsCount() + " allowed terms, more than " + RuleLimits.MAX_ALLOW_TERMS);
            return Collections.emptyList();
        }
        Set<TermPattern> terms = new LinkedHashSet<>();
        for (int index = 0; index < rules.getAllowTermsCount(); index++) {
            TermPattern normalized = term(RuleProblem.Field.ALLOW_TERM, index, RuleProblem.NO_INDEX, rules.getAllowTerms(index));
            if (normalized != null) {
                terms.add(normalized);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(terms));
    }

    private List<RegexRule> regexRules(LiveRules rules) {
        if (rules.getRegexRulesCount() > RuleLimits.MAX_REGEX_RULES) {
            problem(RuleProblem.Field.REGEX_RULE, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY,
                    "there are " + rules.getRegexRulesCount() + " regex rules, more than " + RuleLimits.MAX_REGEX_RULES);
            return Collections.emptyList();
        }
        Set<String> ids = new HashSet<>();
        List<RegexRule> compiled = new ArrayList<>();
        for (int index = 0; index < rules.getRegexRulesCount(); index++) {
            LiveRegexRule rule = rules.getRegexRules(index);
            ruleId(RuleProblem.Field.REGEX_RULE, index, rule.getId(), ids);
            RuleAction action = action(RuleProblem.Field.REGEX_RULE, index, rule.getAction());
            Pattern pattern = pattern(index, rule.getPattern());
            List<String> atoms = pattern == null ? Collections.<String>emptyList() : atoms(index, pattern);
            String target = outcomeTarget(RuleProblem.Field.REGEX_RULE, index, rule.hasOutcomeTarget() ? rule.getOutcomeTarget() : null);
            if (action != null && pattern != null && action != RuleAction.NONE) {
                compiled.add(new RegexRule(rule.getId(), pattern, action, target, atoms));
            }
        }
        return Collections.unmodifiableList(compiled);
    }

    private HeuristicRules heuristics(LiveHeuristics heuristics) {
        Map<Heuristic, HeuristicRule> rules = new EnumMap<>(Heuristic.class);
        heuristic(Heuristic.MESSAGE_RATE, heuristics.hasMessageRate() ? heuristics.getMessageRate() : null, rules);
        heuristic(Heuristic.REPETITION, heuristics.hasRepetition() ? heuristics.getRepetition() : null, rules);
        heuristic(Heuristic.SIMILARITY, heuristics.hasSimilarity() ? heuristics.getSimilarity() : null, rules);
        heuristic(Heuristic.CAPS, heuristics.hasCaps() ? heuristics.getCaps() : null, rules);
        heuristic(Heuristic.LINKS, heuristics.hasLinks() ? heuristics.getLinks() : null, rules);
        heuristic(Heuristic.IP_ADDRESSES, heuristics.hasIpAddresses() ? heuristics.getIpAddresses() : null, rules);
        heuristic(Heuristic.NEW_ACCOUNTS, heuristics.hasNewAccounts() ? heuristics.getNewAccounts() : null, rules);
        return new HeuristicRules(rules, allowedHosts(heuristics));
    }

    private void heuristic(Heuristic heuristic, @Nullable LiveHeuristic configured, Map<Heuristic, HeuristicRule> rules) {
        if (configured == null) {
            return;
        }
        RuleAction action = action(RuleProblem.Field.HEURISTIC, RuleProblem.NO_INDEX, heuristic, configured.getAction());
        if (action == null || action == RuleAction.NONE) {
            return;
        }
        Heuristic.Bounds threshold = heuristic.threshold();
        Heuristic.Bounds window = heuristic.windowSeconds();
        long thresholdValue = threshold.isUsed() ? Integer.toUnsignedLong(configured.getThreshold()) : 0;
        long windowValue = window.isUsed() ? Integer.toUnsignedLong(configured.getWindowSeconds()) : 0;
        boolean valid = true;
        if (!threshold.admits(thresholdValue)) {
            heuristicProblem(heuristic, RuleProblem.Reason.THRESHOLD_OUT_OF_RANGE,
                    heuristic.id() + " needs a threshold from " + threshold.min() + " to " + threshold.max() + ", not " + thresholdValue);
            valid = false;
        }
        if (!window.admits(windowValue)) {
            heuristicProblem(heuristic, RuleProblem.Reason.WINDOW_OUT_OF_RANGE,
                    heuristic.id() + " needs a window from " + window.min() + " to " + window.max() + " seconds, not " + windowValue);
            valid = false;
        }
        if (valid) {
            rules.put(heuristic, new HeuristicRule(heuristic, action, (int) thresholdValue, (int) windowValue));
        }
    }

    private List<String> allowedHosts(LiveHeuristics heuristics) {
        if (heuristics.getLinkAllowlistCount() > RuleLimits.MAX_ALLOWED_HOSTS) {
            problem(RuleProblem.Field.ALLOWED_HOST, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY,
                    "there are " + heuristics.getLinkAllowlistCount() + " allowed hosts, more than " + RuleLimits.MAX_ALLOWED_HOSTS);
            return Collections.emptyList();
        }
        Set<String> hosts = new LinkedHashSet<>();
        for (int index = 0; index < heuristics.getLinkAllowlistCount(); index++) {
            String entry = heuristics.getLinkAllowlist(index);
            String host = codePoints(entry) > RuleLimits.MAX_HOST_LENGTH ? null : allowedHost(TextNormalizer.fold(entry));
            if (host == null) {
                problem(RuleProblem.Field.ALLOWED_HOST, index, RuleProblem.Reason.INVALID_HOST, "\"" + entry + "\" is not a host name");
            } else {
                hosts.add(host);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(hosts));
    }

    private static @Nullable String allowedHost(String folded) {
        int index = 0;
        while (index < folded.length()) {
            int codePoint = folded.codePointAt(index);
            if (!LinkScanner.isHostCharacter(codePoint)) {
                return null;
            }
            index += Character.charCount(codePoint);
        }
        String host = LinkScanner.hostOf(folded);
        return host != null && host.equals(folded) ? host : null;
    }

    private void ruleId(RuleProblem.Field field, int index, String id, Set<String> ids) {
        if (!isRuleId(id)) {
            problem(field, index, RuleProblem.Reason.INVALID_ID, "the id \"" + id + "\" must be 1 to 36 letters, digits, underscores, or hyphens");
        } else if (!ids.add(id)) {
            problem(field, index, RuleProblem.Reason.DUPLICATE_ID, "the id \"" + id + "\" is used twice");
        }
    }

    private static boolean isRuleId(String id) {
        return RULE_ID.matcher(id).matches();
    }

    private @Nullable RuleAction action(RuleProblem.Field field, int index, LiveRuleAction action) {
        return action(field, index, null, action);
    }

    private @Nullable RuleAction action(RuleProblem.Field field, int index, @Nullable Heuristic heuristic, LiveRuleAction action) {
        switch (action) {
            case LIVE_RULE_ACTION_OFF:
                return RuleAction.NONE;
            case LIVE_RULE_ACTION_FLAG:
                return RuleAction.FLAG;
            case LIVE_RULE_ACTION_WARN:
                return RuleAction.WARN;
            case LIVE_RULE_ACTION_BLOCK:
                return RuleAction.BLOCK;
            case LIVE_RULE_ACTION_UNSPECIFIED:
            case UNRECOGNIZED:
                break;
        }
        problems.add(new RuleProblem(field, index, RuleProblem.NO_INDEX, heuristic, RuleProblem.NO_CODE_POINT, RuleProblem.Reason.MISSING_ACTION, "no action is chosen"));
        return null;
    }

    private @Nullable MatchMode matchMode(int index, LiveTermList list) {
        switch (list.getMatchMode()) {
            case LIVE_MATCH_MODE_WHOLE_WORD:
                return MatchMode.WHOLE_WORD;
            case LIVE_MATCH_MODE_ANYWHERE:
                return MatchMode.ANYWHERE;
            case LIVE_MATCH_MODE_PREFIX:
                return MatchMode.PREFIX;
            case LIVE_MATCH_MODE_SUFFIX:
                return MatchMode.SUFFIX;
            case LIVE_MATCH_MODE_UNSPECIFIED:
            case UNRECOGNIZED:
                break;
        }
        problem(RuleProblem.Field.TERM_LIST, index, RuleProblem.Reason.MISSING_MATCH_MODE, "no match mode is chosen");
        return null;
    }

    private @Nullable TermPattern term(RuleProblem.Field field, int index, int itemIndex, String term) {
        int length = codePoints(term);
        if (length > RuleLimits.MAX_TERM_LENGTH) {
            problem(field, index, itemIndex, RuleProblem.Reason.TOO_LONG,
                    "a term is " + length + " characters long, more than " + RuleLimits.MAX_TERM_LENGTH);
            return null;
        }
        NormalizedText normalized = TextNormalizer.normalize(term);
        if (normalized.isEmpty()) {
            problem(field, index, itemIndex, RuleProblem.Reason.EMPTY_AFTER_NORMALIZATION, "\"" + term + "\" has no letters or digits");
            return null;
        }
        return TermPattern.of(normalized);
    }

    private @Nullable Pattern pattern(int index, String source) {
        int length = codePoints(source);
        if (length > RuleLimits.MAX_PATTERN_LENGTH) {
            problem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.Reason.TOO_LONG,
                    "the pattern is " + length + " characters long, more than " + RuleLimits.MAX_PATTERN_LENGTH);
            return null;
        }
        Pattern pattern;
        try {
            pattern = RegexRule.compile(source);
        } catch (PatternSyntaxException e) {
            problem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.Reason.INVALID_PATTERN, "the pattern is invalid: " + e.getDescription());
            return null;
        }
        int size = pattern.programSize();
        if (size > RuleLimits.MAX_PROGRAM_SIZE) {
            problem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.Reason.PROGRAM_TOO_LARGE,
                    "the pattern compiles to " + size + " instructions, more than " + RuleLimits.MAX_PROGRAM_SIZE);
            return null;
        }
        programSize += size;
        if (programSize > RuleLimits.MAX_TOTAL_PROGRAM_SIZE) {
            problem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.Reason.PROGRAM_TOO_LARGE,
                    "the regex rules compile to more than " + RuleLimits.MAX_TOTAL_PROGRAM_SIZE + " instructions together");
            return null;
        }
        return pattern;
    }

    private List<String> atoms(int index, Pattern pattern) {
        RegexLiterals literals = RegexLiterals.of(pattern.pattern());
        OptionalInt unmatchable = literals.unmatchableCodePoint();
        if (unmatchable.isPresent()) {
            int codePoint = unmatchable.getAsInt();
            problems.add(new RuleProblem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.NO_INDEX, null, codePoint,
                    RuleProblem.Reason.UNMATCHABLE_LITERAL, "the pattern holds " + RuleProblem.describe(codePoint)
                            + ", which never appears in the folded chat text that rules match"));
            return Collections.emptyList();
        }
        List<String> atoms = literals.requiredAtoms();
        if (atoms.isEmpty() && ++unfilteredRegexRules > RuleLimits.MAX_UNFILTERED_REGEX_RULES) {
            problem(RuleProblem.Field.REGEX_RULE, index, RuleProblem.Reason.NEEDS_LITERAL,
                    "only " + RuleLimits.MAX_UNFILTERED_REGEX_RULES + " patterns may go without text of at least "
                            + RegexLiterals.MIN_ATOM_CODE_POINTS + " characters that every match contains");
        }
        return atoms;
    }

    private static int codePoints(String text) {
        return text.codePointCount(0, text.length());
    }

    private @Nullable String outcomeTarget(RuleProblem.Field field, int index, @Nullable String target) {
        if (target == null || target.isEmpty()) {
            return null;
        }
        int length = codePoints(target);
        if (length > RuleLimits.MAX_OUTCOME_TARGET_LENGTH) {
            problem(field, index, RuleProblem.Reason.TOO_LONG,
                    "the outcome target is " + length + " characters long, more than " + RuleLimits.MAX_OUTCOME_TARGET_LENGTH);
            return null;
        }
        return target;
    }

    private void problem(RuleProblem.Field field, int index, RuleProblem.Reason reason, String detail) {
        problem(field, index, RuleProblem.NO_INDEX, reason, detail);
    }

    private void problem(RuleProblem.Field field, int index, int itemIndex, RuleProblem.Reason reason, String detail) {
        problems.add(new RuleProblem(field, index, itemIndex, null, RuleProblem.NO_CODE_POINT, reason, detail));
    }

    private void heuristicProblem(Heuristic heuristic, RuleProblem.Reason reason, String detail) {
        problems.add(new RuleProblem(RuleProblem.Field.HEURISTIC, RuleProblem.NO_INDEX, RuleProblem.NO_INDEX, heuristic, RuleProblem.NO_CODE_POINT, reason, detail));
    }
}
