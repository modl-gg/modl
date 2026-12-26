package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import gg.modl.chat.text.TextNormalizer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;

final class RegexLiterals {
    static final int MIN_ATOM_CODE_POINTS = 2;

    private static final int MAX_EXACT = 16;
    private static final int MAX_ATOMS = 32;
    private static final int HEX = 16;
    private static final int HEX_PAIR = 2;
    private static final int MAX_REPEAT_DIGITS = 4;
    private static final int ASCII_LIMIT = 0x80;
    private static final int CASE_OFFSET = 'a' - 'A';
    private static final String CLASS_ESCAPES_WITH_NAMES = "pP";
    private static final String EMPTY_WIDTH_ESCAPES = "bBAz";
    private static final String CLASS_ESCAPES = "dDsSwWC";
    private static final String CONTROL_ESCAPES = "aftnrv";
    private static final String CONTROL_CHARACTERS = "\u0007\u000c\t\n\r\u000b";
    private static final String IGNORED_FLAGS = "msU";
    private static final String POSIX_CLASS_START = "[:";
    private static final String POSIX_CLASS_END = ":]";
    private static final String QUOTE_END = "\\E";

    private final String pattern;
    private int position;
    private boolean caseInsensitive = (RegexRule.FLAGS & Pattern.CASE_INSENSITIVE) != 0;
    private int unmatchable = TextNormalizer.NO_SINGLE_CODE_POINT;
    private int literalBase = TextNormalizer.NO_BASE;
    private final List<String> requiredAtoms;

    private RegexLiterals(String pattern) {
        this.pattern = pattern;
        this.requiredAtoms = parse();
    }

    static RegexLiterals of(String pattern) {
        return new RegexLiterals(pattern);
    }

    List<String> requiredAtoms() {
        return requiredAtoms;
    }

    OptionalInt unmatchableCodePoint() {
        return unmatchable == TextNormalizer.NO_SINGLE_CODE_POINT ? OptionalInt.empty() : OptionalInt.of(unmatchable);
    }

    private List<String> parse() {
        Set<String> atoms;
        try {
            Info root = alternation();
            if (position != pattern.length()) {
                return Collections.emptyList();
            }
            atoms = root.requirement();
        } catch (Unsupported e) {
            return Collections.emptyList();
        }
        if (atoms == null || atoms.size() > MAX_ATOMS) {
            return Collections.emptyList();
        }
        for (String atom : atoms) {
            if (atom.codePointCount(0, atom.length()) < MIN_ATOM_CODE_POINTS) {
                return Collections.emptyList();
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(new TreeSet<>(atoms)));
    }

    private Info alternation() throws Unsupported {
        Info result = concatenation();
        while (at('|')) {
            position++;
            result = Info.either(result, concatenation());
        }
        return result;
    }

    private Info concatenation() throws Unsupported {
        List<Info> parts = new ArrayList<>();
        literalBase = TextNormalizer.NO_BASE;
        while (position < pattern.length() && !at('|') && !at(')')) {
            Info atom = atom();
            if (atom != null) {
                parts.add(quantified(atom));
            }
        }
        return Info.sequence(parts);
    }

    private @Nullable Info atom() throws Unsupported {
        int codePoint = pattern.codePointAt(position);
        switch (codePoint) {
            case '(':
                return group();
            case '[':
                skipClass();
                return withoutBase(Info.ANY);
            case '.':
                position++;
                return withoutBase(Info.ANY);
            case '^':
            case '$':
                position++;
                return withoutBase(Info.EMPTY);
            case '\\':
                return escape();
            case '*':
            case '+':
            case '?':
            case '{':
                throw new Unsupported();
            default:
                position += Character.charCount(codePoint);
                return literal(codePoint);
        }
    }

    private @Nullable Info group() throws Unsupported {
        position++;
        boolean enclosing = caseInsensitive;
        if (at('?')) {
            position++;
            if (at(':')) {
                position++;
            } else if (at('P') || at('<')) {
                skipGroupName();
            } else {
                boolean flags = caseInsensitive;
                boolean negated = false;
                while (true) {
                    char flag = next();
                    if (flag == 'i') {
                        flags = !negated;
                    } else if (flag == '-' && !negated) {
                        negated = true;
                    } else if (flag == ')') {
                        caseInsensitive = flags;
                        return null;
                    } else if (flag == ':') {
                        caseInsensitive = flags;
                        break;
                    } else if (IGNORED_FLAGS.indexOf(flag) < 0) {
                        throw new Unsupported();
                    }
                }
            }
        }
        Info inner = alternation();
        expect(')');
        caseInsensitive = enclosing;
        return withoutBase(inner);
    }

    private void skipGroupName() throws Unsupported {
        if (at('P')) {
            position++;
        }
        expect('<');
        int end = pattern.indexOf('>', position);
        if (end < 0) {
            throw new Unsupported();
        }
        position = end + 1;
    }

    private Info quantified(Info atom) throws Unsupported {
        Info result = atom;
        while (position < pattern.length()) {
            char operator = pattern.charAt(position);
            if (operator == '*') {
                position++;
                result = withoutBase(Info.ANY);
            } else if (operator == '+') {
                position++;
                result = result.atLeastOnce();
            } else if (operator == '?') {
                position++;
                result = withoutBase(result.optional());
            } else if (operator == '{') {
                result = repeated(result);
            } else {
                break;
            }
            if (at('?')) {
                position++;
            }
        }
        return result;
    }

    private Info repeated(Info atom) throws Unsupported {
        position++;
        int min = number();
        int max = min;
        if (at(',')) {
            position++;
            max = at('}') ? Integer.MAX_VALUE : number();
        }
        expect('}');
        if (min == 0) {
            return withoutBase(max == 1 ? atom.optional() : Info.ANY);
        }
        return min == 1 && max == 1 ? atom : atom.atLeastOnce();
    }

    private int number() throws Unsupported {
        int start = position;
        while (position < pattern.length() && isAsciiDigit(pattern.charAt(position))) {
            position++;
        }
        if (position == start || position - start > MAX_REPEAT_DIGITS) {
            throw new Unsupported();
        }
        return Integer.parseInt(pattern.substring(start, position));
    }

    private Info escape() throws Unsupported {
        position++;
        if (position >= pattern.length()) {
            throw new Unsupported();
        }
        int escaped = pattern.codePointAt(position);
        position += Character.charCount(escaped);
        if (escaped >= ASCII_LIMIT) {
            throw new Unsupported();
        }
        char letter = (char) escaped;
        if (EMPTY_WIDTH_ESCAPES.indexOf(letter) >= 0) {
            return withoutBase(Info.EMPTY);
        }
        if (CLASS_ESCAPES.indexOf(letter) >= 0) {
            return withoutBase(Info.ANY);
        }
        if (CLASS_ESCAPES_WITH_NAMES.indexOf(letter) >= 0) {
            skipClassName();
            return withoutBase(Info.ANY);
        }
        if (letter == 'Q') {
            return quoted();
        }
        if (letter == 'x') {
            return literal(hexValue());
        }
        int control = CONTROL_ESCAPES.indexOf(letter);
        if (control >= 0) {
            return literal(CONTROL_CHARACTERS.charAt(control));
        }
        if (isAsciiWordCharacter(letter)) {
            throw new Unsupported();
        }
        return literal(letter);
    }

    private Info quoted() throws Unsupported {
        List<Info> parts = new ArrayList<>();
        while (position < pattern.length() && !pattern.startsWith(QUOTE_END, position)) {
            int codePoint = pattern.codePointAt(position);
            position += Character.charCount(codePoint);
            parts.add(literal(codePoint));
        }
        if (pattern.startsWith(QUOTE_END, position)) {
            position += QUOTE_END.length();
        }
        if (parts.size() != 1 && atQuantifier()) {
            throw new Unsupported();
        }
        return Info.sequence(parts);
    }

    private boolean atQuantifier() {
        return at('?') || at('*') || at('+') || at('{');
    }

    private int hexValue() throws Unsupported {
        int start;
        int end;
        if (at('{')) {
            start = position + 1;
            end = pattern.indexOf('}', start);
            if (end < 0) {
                throw new Unsupported();
            }
            position = end + 1;
        } else {
            start = position;
            end = position + HEX_PAIR;
            if (end > pattern.length()) {
                throw new Unsupported();
            }
            position = end;
        }
        try {
            return Integer.parseInt(pattern.substring(start, end), HEX);
        } catch (NumberFormatException e) {
            throw new Unsupported();
        }
    }

    private void skipClassName() throws Unsupported {
        if (position >= pattern.length()) {
            throw new Unsupported();
        }
        if (at('{')) {
            int end = pattern.indexOf('}', position);
            if (end < 0) {
                throw new Unsupported();
            }
            position = end + 1;
        } else {
            position += Character.charCount(pattern.codePointAt(position));
        }
    }

    private void skipClass() throws Unsupported {
        position++;
        if (at('^')) {
            position++;
        }
        if (at(']')) {
            position++;
        }
        while (true) {
            if (position >= pattern.length()) {
                throw new Unsupported();
            }
            if (pattern.startsWith(POSIX_CLASS_START, position)) {
                int end = pattern.indexOf(POSIX_CLASS_END, position + POSIX_CLASS_START.length());
                if (end < 0) {
                    throw new Unsupported();
                }
                position = end + POSIX_CLASS_END.length();
                continue;
            }
            char current = pattern.charAt(position);
            if (current == ']') {
                position++;
                return;
            }
            if (current == '\\') {
                position++;
                if (position >= pattern.length()) {
                    throw new Unsupported();
                }
                char escaped = pattern.charAt(position);
                position++;
                if (CLASS_ESCAPES_WITH_NAMES.indexOf(escaped) >= 0 || escaped == 'x') {
                    skipClassEscapeArgument(escaped);
                }
                continue;
            }
            position += Character.charCount(pattern.codePointAt(position));
        }
    }

    private void skipClassEscapeArgument(char escaped) throws Unsupported {
        if (escaped == 'x' && !at('{')) {
            position += HEX_PAIR;
            return;
        }
        skipClassName();
    }

    private Info literal(int codePoint) {
        int folded = TextNormalizer.foldedCodePoint(codePoint);
        boolean mark = TextNormalizer.isNonspacingMark(folded);
        boolean folds = folded != TextNormalizer.NO_SINGLE_CODE_POINT
                && (folded == codePoint || (caseInsensitive && sameIgnoringCase(codePoint, folded)));
        boolean staysApart = mark ? TextNormalizer.keepsMarkApart(literalBase, folded) : !TextNormalizer.composesJamo(literalBase, folded);
        boolean survives = folds && staysApart;
        if (!survives) {
            if (unmatchable == TextNormalizer.NO_SINGLE_CODE_POINT) {
                unmatchable = codePoint;
            }
            return withoutBase(Info.ANY);
        }
        if (!mark) {
            literalBase = folded;
        }
        return Info.of(folded);
    }

    private Info withoutBase(Info info) {
        literalBase = TextNormalizer.NO_BASE;
        return info;
    }

    private static boolean sameIgnoringCase(int codePoint, int folded) {
        if (codePoint < ASCII_LIMIT && folded < ASCII_LIMIT) {
            return codePoint >= 'A' && codePoint <= 'Z' && codePoint + CASE_OFFSET == folded;
        }
        return Pattern.compile(Pattern.quote(new String(Character.toChars(codePoint))), Pattern.CASE_INSENSITIVE)
                .matcher(new String(Character.toChars(folded))).matches();
    }

    private boolean at(char expected) {
        return position < pattern.length() && pattern.charAt(position) == expected;
    }

    private void expect(char expected) throws Unsupported {
        if (!at(expected)) {
            throw new Unsupported();
        }
        position++;
    }

    private char next() throws Unsupported {
        if (position >= pattern.length()) {
            throw new Unsupported();
        }
        return pattern.charAt(position++);
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAsciiWordCharacter(char c) {
        return isAsciiDigit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    private static final class Unsupported extends Exception {
        private static final long serialVersionUID = 1L;

        Unsupported() {
            super(null, null, false, false);
        }
    }

    private static final class Info {
        static final Info ANY = new Info(null, null);
        static final Set<String> EMPTY_RUN = Collections.singleton("");
        static final Info EMPTY = new Info(EMPTY_RUN, null);

        private final @Nullable Set<String> exact;
        private final @Nullable Set<String> required;

        private Info(@Nullable Set<String> exact, @Nullable Set<String> required) {
            this.exact = exact;
            this.required = required;
        }

        static Info of(int codePoint) {
            return new Info(Collections.singleton(new String(Character.toChars(codePoint))), null);
        }

        static Info requiring(@Nullable Set<String> atoms) {
            return atoms == null ? ANY : new Info(null, atoms);
        }

        @Nullable Set<String> requirement() {
            return exact != null ? requirementOf(exact) : required;
        }

        Info optional() {
            if (exact != null && exact.size() < MAX_EXACT) {
                Set<String> optional = new LinkedHashSet<>(exact);
                optional.add("");
                return new Info(optional, null);
            }
            return ANY;
        }

        Info atLeastOnce() {
            return requiring(requirement());
        }

        static Info sequence(List<Info> parts) {
            Set<String> run = EMPTY_RUN;
            Set<String> strongest = null;
            boolean exactThroughout = true;
            for (Info part : parts) {
                Set<String> exactPart = part.exact;
                if (exactPart != null) {
                    Set<String> joined = joined(run, exactPart);
                    if (joined != null) {
                        run = joined;
                        continue;
                    }
                    exactThroughout = false;
                    strongest = stronger(strongest, requirementOf(run));
                    run = exactPart;
                    continue;
                }
                exactThroughout = false;
                strongest = stronger(stronger(strongest, requirementOf(run)), part.requirement());
                run = EMPTY_RUN;
            }
            if (exactThroughout) {
                return new Info(run, null);
            }
            return requiring(stronger(strongest, requirementOf(run)));
        }

        private static @Nullable Set<String> joined(Set<String> heads, Set<String> tails) {
            if (heads.size() * tails.size() > MAX_EXACT) {
                return null;
            }
            Set<String> joined = new LinkedHashSet<>();
            for (String head : heads) {
                for (String tail : tails) {
                    joined.add(head + tail);
                }
            }
            return joined;
        }

        private static @Nullable Set<String> requirementOf(Set<String> exact) {
            return exact.contains("") ? null : exact;
        }

        static Info either(Info first, Info second) {
            if (first.exact != null && second.exact != null) {
                Set<String> union = new LinkedHashSet<>(first.exact);
                union.addAll(second.exact);
                if (union.size() <= MAX_EXACT) {
                    return new Info(union, null);
                }
            }
            Set<String> left = first.requirement();
            Set<String> right = second.requirement();
            if (left == null || right == null) {
                return ANY;
            }
            Set<String> union = new LinkedHashSet<>(left);
            union.addAll(right);
            return union.size() > MAX_ATOMS ? ANY : new Info(null, union);
        }

        private static @Nullable Set<String> stronger(@Nullable Set<String> first, @Nullable Set<String> second) {
            if (first == null) {
                return second;
            }
            if (second == null) {
                return first;
            }
            int firstShortest = shortest(first);
            int secondShortest = shortest(second);
            if (firstShortest != secondShortest) {
                return firstShortest > secondShortest ? first : second;
            }
            return second.size() < first.size() ? second : first;
        }

        private static int shortest(Set<String> atoms) {
            int shortest = Integer.MAX_VALUE;
            for (String atom : atoms) {
                shortest = Math.min(shortest, atom.codePointCount(0, atom.length()));
            }
            return shortest;
        }
    }
}
