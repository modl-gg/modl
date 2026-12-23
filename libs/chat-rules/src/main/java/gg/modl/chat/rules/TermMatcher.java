package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class TermMatcher {
    private final List<TermListRule> lists;
    private final AhoCorasick deny;
    private final List<TermPattern> denyPatterns;
    private final int[] patternList;
    private final AhoCorasick allow;
    private final List<TermPattern> allowPatterns;

    private TermMatcher(List<TermListRule> lists, List<TermPattern> denyPatterns, int[] patternList, List<TermPattern> allowPatterns) {
        this.lists = lists;
        this.deny = AhoCorasick.build(keysOf(denyPatterns));
        this.denyPatterns = denyPatterns;
        this.patternList = patternList;
        this.allow = AhoCorasick.build(keysOf(allowPatterns));
        this.allowPatterns = allowPatterns;
    }

    static TermMatcher of(List<TermListRule> lists, List<TermPattern> allowTerms) {
        List<TermPattern> patterns = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        for (int list = 0; list < lists.size(); list++) {
            for (TermPattern term : lists.get(list).terms()) {
                patterns.add(term);
                owners.add(list);
            }
        }
        int[] patternList = new int[patterns.size()];
        for (int i = 0; i < patternList.length; i++) {
            patternList[i] = owners.get(i);
        }
        return new TermMatcher(lists, patterns, patternList, allowTerms);
    }

    private static List<int[]> keysOf(List<TermPattern> patterns) {
        List<int[]> keys = new ArrayList<>(patterns.size());
        for (TermPattern pattern : patterns) {
            keys.add(pattern.keys());
        }
        return keys;
    }

    void match(NormalizedText text, List<RuleHit> hits) {
        if (lists.isEmpty() || text.isEmpty()) {
            return;
        }
        int[] allowedFrom = allowedStarts(text);
        boolean[] matched = new boolean[lists.size()];
        deny.scan(text, (pattern, end) -> {
            int list = patternList[pattern];
            if (matched[list]) {
                return;
            }
            TermPattern term = denyPatterns.get(pattern);
            int start = end - term.length();
            if (lists.get(list).mode().accepts(text, start, end) && allowedFrom[end] > start && term.fits(text, start)) {
                matched[list] = true;
            }
        });
        for (int list = 0; list < matched.length; list++) {
            if (matched[list]) {
                hits.add(lists.get(list).hit());
            }
        }
    }

    private int[] allowedStarts(NormalizedText text) {
        int[] allowedFrom = new int[text.runs() + 1];
        Arrays.fill(allowedFrom, Integer.MAX_VALUE);
        if (allowPatterns.isEmpty()) {
            return allowedFrom;
        }
        allow.scan(text, (pattern, end) -> {
            TermPattern term = allowPatterns.get(pattern);
            int start = end - term.length();
            if (term.fits(text, start)) {
                allowedFrom[end] = Math.min(allowedFrom[end], start);
            }
        });
        for (int end = text.runs() - 1; end >= 0; end--) {
            allowedFrom[end] = Math.min(allowedFrom[end], allowedFrom[end + 1]);
        }
        return allowedFrom;
    }
}
