package gg.modl.backend.database.text;

import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class CaseVariants {
    private static final int LAST_ASCII = 127;
    private static final String ANY = "*";
    private static final String GLOB_SPECIAL = "*?[";
    private static final String REGEX_SPECIAL = "\\.[]{}()*+?^$|";

    private CaseVariants() {
    }

    static boolean needed(String term) {
        return term.codePoints().anyMatch(codePoint -> codePoint > LAST_ASCII && of(codePoint).length > 1);
    }

    static String glob(String term) {
        return ANY + pattern(term, CaseVariants::globLiteral) + ANY;
    }

    static String regex(String term) {
        return pattern(term, CaseVariants::regexLiteral);
    }

    private static String pattern(String term, IntFunction<String> literal) {
        return term.codePoints()
            .mapToObj(codePoint -> {
                int[] variants = of(codePoint);
                return variants.length > 1 ? characterClass(variants) : literal.apply(codePoint);
            })
            .collect(Collectors.joining());
    }

    private static int[] of(int codePoint) {
        return IntStream.of(Character.toLowerCase(codePoint), Character.toUpperCase(codePoint), Character.toTitleCase(codePoint))
            .distinct()
            .toArray();
    }

    private static String characterClass(int... codePoints) {
        return "[" + new String(codePoints, 0, codePoints.length) + "]";
    }

    private static String globLiteral(int codePoint) {
        return GLOB_SPECIAL.indexOf(codePoint) >= 0 ? characterClass(codePoint) : Character.toString(codePoint);
    }

    private static String regexLiteral(int codePoint) {
        String character = Character.toString(codePoint);
        return REGEX_SPECIAL.indexOf(codePoint) >= 0 ? "\\" + character : character;
    }
}
