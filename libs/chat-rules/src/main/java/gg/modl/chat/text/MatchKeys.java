package gg.modl.chat.text;

final class MatchKeys {
    private static final int SMALL_L = 'l';
    private static final int SMALL_I = 'i';

    private MatchKeys() {
    }

    static int of(int codePoint) {
        return codePoint == SMALL_L ? SMALL_I : codePoint;
    }
}
