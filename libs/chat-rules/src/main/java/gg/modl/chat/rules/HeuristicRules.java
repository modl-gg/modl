package gg.modl.chat.rules;

import gg.modl.chat.text.CharacterClasses;
import gg.modl.chat.text.NormalizedText;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class HeuristicRules {
    static final int MIN_CAPS_LETTERS = 8;

    private static final int PERCENT = 100;

    private final Map<Heuristic, HeuristicRule> rules;
    private final List<String> allowedHosts;
    private final LinkScanner links;
    private final SpamWindows windows;

    HeuristicRules(Map<Heuristic, HeuristicRule> rules, List<String> allowedHosts) {
        this.rules = new EnumMap<>(Heuristic.class);
        this.rules.putAll(rules);
        this.allowedHosts = allowedHosts;
        this.links = new LinkScanner(allowedHosts);
        this.windows = new SpamWindows(window(Heuristic.MESSAGE_RATE), window(Heuristic.REPETITION), window(Heuristic.SIMILARITY));
    }

    Map<Heuristic, HeuristicRule> rules() {
        return rules;
    }

    List<String> allowedHosts() {
        return allowedHosts;
    }

    void evaluate(SpeakerContext speaker, String text, NormalizedText normalized, List<RuleHit> hits) {
        SpamCounts counts = spamCounts(speaker, normalized);
        hitWhen(Heuristic.MESSAGE_RATE, rule -> counts.messages() >= rule.threshold(), hits);
        hitWhen(Heuristic.REPETITION, rule -> counts.repetitions() >= rule.threshold(), hits);
        hitWhen(Heuristic.SIMILARITY, rule -> counts.similar() >= rule.threshold(), hits);
        hitWhen(Heuristic.CAPS, rule -> shouting(text, rule.threshold()), hits);
        hitWhen(Heuristic.LINKS, rule -> links.containsDisallowedLink(normalized.folded()), hits);
        hitWhen(Heuristic.IP_ADDRESSES, rule -> AddressScanner.containsAddress(normalized.folded()), hits);
        HeuristicRule newAccounts = rules.get(Heuristic.NEW_ACCOUNTS);
        if (newAccounts != null && !hits.isEmpty() && speaker.isNewerThan(TimeUnit.HOURS.toMillis(newAccounts.threshold()))) {
            hits.add(newAccounts.hit());
        }
    }

    private SpamCounts spamCounts(SpeakerContext speaker, NormalizedText normalized) {
        SpeakerHistory history = speaker.history();
        if (history == null || windows.isOff()) {
            return SpamCounts.SINGLE;
        }
        String key = normalized.isEmpty() ? normalized.folded() : normalized.words();
        int[] sketch = rules.containsKey(Heuristic.SIMILARITY) ? SimilaritySketch.of(normalized) : SimilaritySketch.NONE;
        return history.record(speaker.nowMillis(), MessageHash.of(key), sketch, windows);
    }

    private void hitWhen(Heuristic heuristic, Condition condition, List<RuleHit> hits) {
        HeuristicRule rule = rules.get(heuristic);
        if (rule != null && condition.holds(rule)) {
            hits.add(rule.hit());
        }
    }

    private long window(Heuristic heuristic) {
        HeuristicRule rule = rules.get(heuristic);
        return rule == null ? SpamWindows.OFF : TimeUnit.SECONDS.toMillis(rule.windowSeconds());
    }

    private static boolean shouting(String text, int percent) {
        int letters = 0;
        int upper = 0;
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            index += Character.charCount(codePoint);
            if (CharacterClasses.isLetter(codePoint)) {
                letters++;
                if (CharacterClasses.isUpperCaseLetter(codePoint)) {
                    upper++;
                }
            }
        }
        return letters >= MIN_CAPS_LETTERS && upper * PERCENT >= percent * letters;
    }

    private interface Condition {
        boolean holds(HeuristicRule rule);
    }
}
