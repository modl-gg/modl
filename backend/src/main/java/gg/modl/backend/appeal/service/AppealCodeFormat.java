package gg.modl.backend.appeal.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class AppealCodeFormat {
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    static final int LENGTH = 6;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private AppealCodeFormat() {
    }

    static String generate() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    static String normalize(@Nullable String typed) {
        return typed == null ? "" : WHITESPACE.matcher(typed).replaceAll("").toUpperCase(Locale.ROOT);
    }

    static boolean couldMatch(@Nullable String typed) {
        String code = normalize(typed);
        return code.length() == LENGTH && code.chars().allMatch(letter -> ALPHABET.indexOf(letter) >= 0);
    }

    static boolean matches(String expected, @Nullable String typed) {
        return MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), normalize(typed).getBytes(StandardCharsets.UTF_8));
    }
}
