package gg.modl.chat.rules;

final class MessageHash {
    private static final long OFFSET_BASIS = 0xCBF29CE484222325L;
    private static final long PRIME = 0x100000001B3L;

    private MessageHash() {
    }

    static long of(String message) {
        long hash = OFFSET_BASIS;
        for (int i = 0; i < message.length(); i++) {
            hash = (hash ^ message.charAt(i)) * PRIME;
        }
        return hash;
    }
}
