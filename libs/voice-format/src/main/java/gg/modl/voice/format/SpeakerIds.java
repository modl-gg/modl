package gg.modl.voice.format;

public final class SpeakerIds {
    private static final int UUID_LENGTH = 36;
    private static final int MAX_NAME = 16;

    private SpeakerIds() {
    }

    public static boolean uuid(String value) {
        if (value.length() != UUID_LENGTH) return false;
        for (int i = 0; i < UUID_LENGTH; i++) {
            char c = value.charAt(i);
            boolean dash = i == 8 || i == 13 || i == 18 || i == 23;
            if (dash ? c != '-' : !hex(c)) return false;
        }
        return true;
    }

    public static boolean name(String value) {
        if (value.isEmpty() || value.length() > MAX_NAME) return false;
        int start = 0;
        char first = value.charAt(0);
        if (first == '.' || first == '*' || first == '+') {
            if (value.length() < 2) return false;
            start = 1;
        }
        for (int i = start; i < value.length(); i++) {
            if (!nameChar(value.charAt(i))) return false;
        }
        return true;
    }

    private static boolean hex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static boolean nameChar(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
    }
}
