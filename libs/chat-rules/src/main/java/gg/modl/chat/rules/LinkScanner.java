package gg.modl.chat.rules;

import gg.modl.chat.text.CharacterClasses;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LinkScanner {
    static final int MAX_LABEL_LENGTH = 63;

    private static final char LABEL_SEPARATOR = '.';
    private static final char HYPHEN = '-';
    private static final char PATH_SEPARATOR = '/';
    private static final String SCHEME_SEPARATOR = "://";
    private static final String WEB_PREFIX = "www.";
    private static final int MIN_TOP_LEVEL_LETTERS = 2;
    private static final int MIN_LABELS = 2;
    private static final int MIN_BARE_FIRST_LABEL = 4;
    static final Set<String> CHAT_WORD_TOP_LEVEL_DOMAINS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "am", "as", "at", "be", "by", "do", "how", "in", "is", "it", "my", "no", "now", "so", "to", "us")));

    private static final TopLevelDomains TOP_LEVEL_DOMAINS = TopLevelDomains.INSTANCE;

    private final List<String> allowedSuffixes;
    private final List<String> allowedHosts;

    LinkScanner(List<String> allowedHosts) {
        List<String> suffixes = new ArrayList<>(allowedHosts.size());
        for (String host : allowedHosts) {
            suffixes.add(LABEL_SEPARATOR + host);
        }
        this.allowedHosts = Collections.unmodifiableList(new ArrayList<>(allowedHosts));
        this.allowedSuffixes = Collections.unmodifiableList(suffixes);
    }

    boolean containsDisallowedLink(String folded) {
        int index = 0;
        while (index < folded.length()) {
            int codePoint = folded.codePointAt(index);
            if (!isHostCharacter(codePoint)) {
                index += Character.charCount(codePoint);
                continue;
            }
            int start = index;
            while (index < folded.length() && isHostCharacter(folded.codePointAt(index))) {
                index += Character.charCount(folded.codePointAt(index));
            }
            if (runHoldsDisallowedLink(folded, start, index)) {
                return true;
            }
        }
        return false;
    }

    private boolean runHoldsDisallowedLink(String folded, int start, int end) {
        int pieceStart = start;
        int labelStart = start;
        for (int i = start; i <= end; i++) {
            if (i < end && folded.charAt(i) != LABEL_SEPARATOR) {
                continue;
            }
            int length = i - labelStart;
            if (length == 0 || length > MAX_LABEL_LENGTH) {
                if (isDisallowedLink(folded, pieceStart, labelStart)) {
                    return true;
                }
                pieceStart = i + 1;
            }
            labelStart = i + 1;
        }
        return pieceStart < end && isDisallowedLink(folded, pieceStart, end);
    }

    private boolean isDisallowedLink(String folded, int start, int end) {
        String host = hostOf(folded.substring(start, end));
        return host != null && isLink(host, folded, start, end) && !allows(host);
    }

    static @Nullable String hostOf(String candidate) {
        int start = 0;
        int end = candidate.length();
        while (start < end && isTrimmed(candidate.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(candidate.charAt(end - 1))) {
            end--;
        }
        String host = candidate.substring(start, end);
        int labels = 0;
        int labelStart = 0;
        for (int i = 0; i <= host.length(); i++) {
            if (i < host.length() && host.charAt(i) != LABEL_SEPARATOR) {
                continue;
            }
            int length = i - labelStart;
            if (length == 0 || length > MAX_LABEL_LENGTH) {
                return null;
            }
            labels++;
            if (i == host.length() && !isTopLevelCandidate(host.substring(labelStart))) {
                return null;
            }
            labelStart = i + 1;
        }
        return labels >= MIN_LABELS ? host : null;
    }

    static boolean isHostCharacter(int codePoint) {
        return CharacterClasses.isWordCharacter(codePoint) || codePoint == HYPHEN || codePoint == LABEL_SEPARATOR;
    }

    private static boolean isLink(String host, String folded, int start, int end) {
        return host.startsWith(WEB_PREFIX)
                || folded.startsWith(SCHEME_SEPARATOR, start - SCHEME_SEPARATOR.length())
                || (end < folded.length() && folded.charAt(end) == PATH_SEPARATOR)
                || (TOP_LEVEL_DOMAINS.contains(topLevelLabel(host)) && !isMissingSpace(host));
    }

    private static boolean isMissingSpace(String host) {
        int firstDot = host.indexOf(LABEL_SEPARATOR);
        return firstDot == host.lastIndexOf(LABEL_SEPARATOR) && host.codePointCount(0, firstDot) < MIN_BARE_FIRST_LABEL
                && CHAT_WORD_TOP_LEVEL_DOMAINS.contains(topLevelLabel(host));
    }

    private boolean allows(String host) {
        for (int i = 0; i < allowedHosts.size(); i++) {
            if (host.equals(allowedHosts.get(i)) || host.endsWith(allowedSuffixes.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static String topLevelLabel(String host) {
        return host.substring(host.lastIndexOf(LABEL_SEPARATOR) + 1);
    }

    private static boolean isTopLevelCandidate(String label) {
        if (TOP_LEVEL_DOMAINS.contains(label)) {
            return true;
        }
        int letters = 0;
        int index = 0;
        while (index < label.length()) {
            int codePoint = label.codePointAt(index);
            if (CharacterClasses.isLetter(codePoint)) {
                letters++;
            } else if (!CharacterClasses.isMark(codePoint)) {
                return false;
            }
            index += Character.charCount(codePoint);
        }
        return letters >= MIN_TOP_LEVEL_LETTERS;
    }

    private static boolean isTrimmed(char c) {
        return c == LABEL_SEPARATOR || c == HYPHEN;
    }
}
