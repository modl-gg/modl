package gg.modl.chat.rules;

final class SpamCounts {
    static final SpamCounts SINGLE = new SpamCounts(1, 1, 1);

    private final int messages;
    private final int repetitions;
    private final int similar;

    SpamCounts(int messages, int repetitions, int similar) {
        this.messages = messages;
        this.repetitions = repetitions;
        this.similar = similar;
    }

    int messages() {
        return messages;
    }

    int repetitions() {
        return repetitions;
    }

    int similar() {
        return similar;
    }
}
