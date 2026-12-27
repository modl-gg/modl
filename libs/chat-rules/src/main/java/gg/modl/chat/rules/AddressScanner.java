package gg.modl.chat.rules;

import gg.modl.address.IpLiteral;

final class AddressScanner {
    private static final char DOT = '.';
    private static final char COLON = ':';
    private static final String SINGLE_COLON = ":";
    private static final String IPV6_COMPRESSION = "::";
    private static final String REPEATED_DOTS = "..";
    private static final int MIN_IPV6_COLONS = 2;
    private static final int MIN_IPV6_GROUPS = 2;

    private AddressScanner() {
    }

    static boolean containsAddress(String folded) {
        int index = 0;
        while (index < folded.length()) {
            if (!isIpv6Character(folded.charAt(index))) {
                index++;
                continue;
            }
            int start = index;
            while (index < folded.length() && isIpv6Character(folded.charAt(index))) {
                index++;
            }
            if (containsAddress(folded, start, index)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAddress(String folded, int start, int end) {
        String run = folded.substring(start, end);
        if (isIpv6(trimSingleColons(trimDots(run)))) {
            return true;
        }
        int index = 0;
        while (index < run.length()) {
            if (!isIpv4Character(run.charAt(index))) {
                index++;
                continue;
            }
            int from = index;
            while (index < run.length() && isIpv4Character(run.charAt(index))) {
                index++;
            }
            if (containsIpv4(run.substring(from, index))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIpv4(String candidate) {
        int start = 0;
        int gap = candidate.indexOf(REPEATED_DOTS);
        while (gap >= 0) {
            if (IpLiteral.isIpv4Literal(trimDots(candidate.substring(start, gap)))) {
                return true;
            }
            start = gap + REPEATED_DOTS.length();
            gap = candidate.indexOf(REPEATED_DOTS, start);
        }
        return IpLiteral.isIpv4Literal(trimDots(candidate.substring(start)));
    }

    private static boolean isIpv6(String run) {
        int colons = 0;
        int groups = 0;
        boolean digit = false;
        boolean inGroup = false;
        for (int i = 0; i < run.length(); i++) {
            char c = run.charAt(i);
            if (c == COLON) {
                colons++;
                inGroup = false;
                continue;
            }
            if (!inGroup) {
                groups++;
                inGroup = true;
            }
            digit |= c >= '0' && c <= '9';
        }
        return colons >= MIN_IPV6_COLONS && groups >= MIN_IPV6_GROUPS && digit && IpLiteral.isIpv6Literal(run);
    }

    private static String trimDots(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == DOT) {
            start++;
        }
        while (end > start && value.charAt(end - 1) == DOT) {
            end--;
        }
        return value.substring(start, end);
    }

    private static String trimSingleColons(String value) {
        int start = value.startsWith(SINGLE_COLON) && !value.startsWith(IPV6_COMPRESSION) ? 1 : 0;
        int end = value.endsWith(SINGLE_COLON) && !value.endsWith(IPV6_COMPRESSION) ? value.length() - 1 : value.length();
        return start < end ? value.substring(start, end) : "";
    }

    private static boolean isIpv4Character(char c) {
        return (c >= '0' && c <= '9') || c == DOT;
    }

    private static boolean isIpv6Character(char c) {
        return isIpv4Character(c) || (c >= 'a' && c <= 'f') || c == COLON;
    }
}
