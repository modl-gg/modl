package gg.modl.chat.rules;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class RegexRules {
    private final List<RegexRule> rules;
    private final boolean[] unfiltered;
    private final int[] ruleOfAtom;
    private final @Nullable AhoCorasick atoms;

    RegexRules(List<RegexRule> rules) {
        this.rules = rules;
        this.unfiltered = new boolean[rules.size()];
        List<int[]> atomCodePoints = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        for (int rule = 0; rule < rules.size(); rule++) {
            List<String> required = rules.get(rule).atoms();
            unfiltered[rule] = required.isEmpty();
            for (String atom : required) {
                atomCodePoints.add(codePoints(atom));
                owners.add(rule);
            }
        }
        this.ruleOfAtom = new int[owners.size()];
        for (int i = 0; i < ruleOfAtom.length; i++) {
            ruleOfAtom[i] = owners.get(i);
        }
        this.atoms = atomCodePoints.isEmpty() ? null : AhoCorasick.build(atomCodePoints);
    }

    List<RegexRule> rules() {
        return rules;
    }

    void match(String folded, List<RuleHit> hits) {
        if (rules.isEmpty()) {
            return;
        }
        boolean[] candidates = unfiltered.clone();
        if (atoms != null) {
            atoms.scan(folded, (atom, end) -> candidates[ruleOfAtom[atom]] = true);
        }
        for (int rule = 0; rule < candidates.length; rule++) {
            RegexRule regex = rules.get(rule);
            if (candidates[rule] && regex.matches(folded)) {
                hits.add(regex.hit());
            }
        }
    }

    private static int[] codePoints(String atom) {
        int[] codePoints = new int[atom.codePointCount(0, atom.length())];
        int index = 0;
        for (int i = 0; i < codePoints.length; i++) {
            codePoints[i] = atom.codePointAt(index);
            index += Character.charCount(codePoints[i]);
        }
        return codePoints;
    }
}
