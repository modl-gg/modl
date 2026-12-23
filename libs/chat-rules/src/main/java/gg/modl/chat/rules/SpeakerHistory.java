package gg.modl.chat.rules;

public final class SpeakerHistory {
    public static final int MESSAGES = 5;
    public static final int TIMESTAMPS = 30;

    private final long[] timestamps = new long[TIMESTAMPS];
    private final long[] messageTimes = new long[MESSAGES];
    private final String[] messages = new String[MESSAGES];
    private final int[][] sketches = new int[MESSAGES][];
    private int timestampCount;
    private int nextTimestamp;
    private int messageCount;
    private int nextMessage;

    public SpeakerHistory() {
        for (int i = 0; i < MESSAGES; i++) {
            messages[i] = "";
            sketches[i] = SimilaritySketch.NONE;
        }
    }

    synchronized SpamCounts record(long now, String message, int[] sketch, SpamWindows windows) {
        int rate = 1;
        for (int i = 0; i < timestampCount; i++) {
            if (within(now, timestamps[i], windows.rateMillis())) {
                rate++;
            }
        }
        int repetitions = 1;
        int similar = 1;
        for (int i = 0; i < messageCount; i++) {
            if (within(now, messageTimes[i], windows.repetitionMillis()) && messages[i].equals(message)) {
                repetitions++;
            }
            if (within(now, messageTimes[i], windows.similarityMillis()) && SimilaritySketch.similar(sketches[i], sketch)) {
                similar++;
            }
        }
        timestamps[nextTimestamp] = now;
        nextTimestamp = (nextTimestamp + 1) % TIMESTAMPS;
        timestampCount = Math.min(TIMESTAMPS, timestampCount + 1);
        messageTimes[nextMessage] = now;
        messages[nextMessage] = message;
        sketches[nextMessage] = sketch;
        nextMessage = (nextMessage + 1) % MESSAGES;
        messageCount = Math.min(MESSAGES, messageCount + 1);
        return new SpamCounts(rate, repetitions, similar);
    }

    private static boolean within(long now, long then, long windowMillis) {
        return windowMillis != SpamWindows.OFF && then <= now && now - then < windowMillis;
    }
}
