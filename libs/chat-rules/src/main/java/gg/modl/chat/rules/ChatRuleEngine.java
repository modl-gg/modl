package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;
import gg.modl.chat.text.Sha256;
import gg.modl.chat.text.TextNormalizer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class ChatRuleEngine {
    private static final String FINGERPRINT_FORMAT = "modl-chat-rules 2";
    private static final int TYPICAL_HITS = 4;

    private final List<TermListRule> termLists;
    private final List<TermPattern> allowTerms;
    private final TermMatcher terms;
    private final RegexRules regexRules;
    private final HeuristicRules heuristics;
    private volatile @Nullable String fingerprint;

    ChatRuleEngine(List<TermListRule> termLists, List<TermPattern> allowTerms, RegexRules regexRules, HeuristicRules heuristics) {
        this.termLists = termLists;
        this.allowTerms = allowTerms;
        this.terms = TermMatcher.of(termLists, allowTerms);
        this.regexRules = regexRules;
        this.heuristics = heuristics;
    }

    public RuleVerdict evaluate(SpeakerContext speaker, String message) {
        String text = bounded(message);
        NormalizedText normalized = TextNormalizer.normalize(text);
        List<RuleHit> hits = new ArrayList<>(TYPICAL_HITS);
        terms.match(normalized, hits);
        regexRules.match(normalized.folded(), hits);
        heuristics.evaluate(speaker, text, normalized, hits);
        return new RuleVerdict(hits, normalized);
    }

    public static String behaviorRecord() {
        return EngineBehavior.record();
    }

    public String fingerprint() {
        String known = fingerprint;
        if (known == null) {
            known = computeFingerprint();
            fingerprint = known;
        }
        return known;
    }

    private static String bounded(String message) {
        if (message.length() <= RuleLimits.MAX_INPUT_LENGTH) {
            return message;
        }
        int end = RuleLimits.MAX_INPUT_LENGTH;
        if (Character.isHighSurrogate(message.charAt(end - 1))) {
            end--;
        }
        return message.substring(0, end);
    }

    private String computeFingerprint() {
        StringBuilder canonical = new StringBuilder(FINGERPRINT_FORMAT).append('\n')
                .append("engine ").append(EngineBehavior.VERSION).append('\n')
                .append(EngineBehavior.dataVersions());
        for (TermListRule list : termLists) {
            canonical.append("terms ").append(list.id()).append(' ').append(list.mode()).append(' ').append(list.action()).append(' ')
                    .append(String.valueOf(list.outcomeTarget())).append('\n');
            for (String term : sortedCanonical(list.terms())) {
                canonical.append(' ').append(term).append('\n');
            }
        }
        for (String term : sortedCanonical(allowTerms)) {
            canonical.append("allow ").append(term).append('\n');
        }
        for (RegexRule rule : regexRules.rules()) {
            canonical.append("regex ").append(rule.id()).append(' ').append(rule.action()).append(' ')
                    .append(String.valueOf(rule.outcomeTarget())).append(' ').append(rule.pattern()).append('\n');
        }
        for (Map.Entry<Heuristic, HeuristicRule> entry : heuristics.rules().entrySet()) {
            HeuristicRule rule = entry.getValue();
            canonical.append("heuristic ").append(entry.getKey().id()).append(' ').append(rule.action()).append(' ')
                    .append(rule.threshold()).append(' ').append(rule.windowSeconds()).append('\n');
        }
        List<String> hosts = new ArrayList<>(heuristics.allowedHosts());
        Collections.sort(hosts);
        for (String host : hosts) {
            canonical.append("host ").append(host).append('\n');
        }
        return Sha256.hex(canonical.toString());
    }

    private static List<String> sortedCanonical(List<TermPattern> terms) {
        List<String> canonical = new ArrayList<>(terms.size());
        for (TermPattern term : terms) {
            canonical.add(term.canonical());
        }
        Collections.sort(canonical);
        return canonical;
    }
}
