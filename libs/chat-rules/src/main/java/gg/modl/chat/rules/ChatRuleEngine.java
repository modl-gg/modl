package gg.modl.chat.rules;

import gg.modl.chat.text.CharacterClasses;
import gg.modl.chat.text.NormalizedText;
import gg.modl.chat.text.TextNormalizer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class ChatRuleEngine {
    private static final String FINGERPRINT_FORMAT = "modl-chat-rules 1";
    private static final String DIGEST = "SHA-256";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int NIBBLE = 4;
    private static final int NIBBLE_MASK = 0xF;
    private static final int TYPICAL_HITS = 4;

    private final List<TermListRule> termLists;
    private final List<TermPattern> allowTerms;
    private final TermMatcher terms;
    private final List<RegexRule> regexRules;
    private final HeuristicRules heuristics;
    private final String fingerprint;

    ChatRuleEngine(List<TermListRule> termLists, List<TermPattern> allowTerms, List<RegexRule> regexRules, HeuristicRules heuristics) {
        this.termLists = termLists;
        this.allowTerms = allowTerms;
        this.terms = TermMatcher.of(termLists, allowTerms);
        this.regexRules = regexRules;
        this.heuristics = heuristics;
        this.fingerprint = computeFingerprint();
    }

    public RuleVerdict evaluate(SpeakerContext speaker, String message) {
        String text = bounded(message);
        NormalizedText normalized = TextNormalizer.normalize(text);
        List<RuleHit> hits = new ArrayList<>(TYPICAL_HITS);
        terms.match(normalized, hits);
        for (RegexRule rule : regexRules) {
            if (rule.matches(normalized.folded())) {
                hits.add(rule.hit());
            }
        }
        heuristics.evaluate(speaker, text, normalized, hits);
        return new RuleVerdict(hits, normalized);
    }

    public String fingerprint() {
        return fingerprint;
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
                .append("unicode ").append(CharacterClasses.unicodeVersion()).append('\n');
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
        for (RegexRule rule : regexRules) {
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
        return sha256(canonical.toString());
    }

    private static List<String> sortedCanonical(List<TermPattern> terms) {
        List<String> canonical = new ArrayList<>(terms.size());
        for (TermPattern term : terms) {
            canonical.add(term.canonical());
        }
        Collections.sort(canonical);
        return canonical;
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance(DIGEST).digest(text.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                hex[2 * i] = HEX[(digest[i] >> NIBBLE) & NIBBLE_MASK];
                hex[2 * i + 1] = HEX[digest[i] & NIBBLE_MASK];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK has no " + DIGEST, e);
        }
    }
}
