package gg.modl.minecraft.core.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMessageCacheTest {
    private static final String SERVER = "lobby";
    private static final String PLAYER_UUID = "11111111-1111-1111-1111-111111111111";
    private static final String PLAYER_NAME = "Notch";
    private static final String OTHER_UUID = "22222222-2222-2222-2222-222222222222";
    private static final String OTHER_NAME = "Herobrine";
    private static final Pattern BACKEND_CHAT_LINE = Pattern.compile("^\\d{1,2}:\\d{2}:\\d{2} " + PLAYER_NAME + ": hello there$");
    private static final int CAPACITY_BELOW_REPORT_LOOKBACK = 5;
    private static final int LARGE_CAPACITY = 200;
    private static final long MAX_AGE_MS = TimeUnit.MINUTES.toMillis(10);
    private static final long IMMEDIATE_EXPIRY_MS = 1;

    @Test
    void oldestMessagesAreEvictedOnceCapacityIsReached() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        for (int i = 0; i < CAPACITY_BELOW_REPORT_LOOKBACK + 3; i++) {
            cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "m" + i);
        }

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertEquals(CAPACITY_BELOW_REPORT_LOOKBACK, lines.size());
        assertTrue(lines.get(0).endsWith(": m3"));
        assertTrue(lines.get(CAPACITY_BELOW_REPORT_LOOKBACK - 1).endsWith(": m7"));
    }

    @Test
    void aBusyWindowIsCappedAndEndsWithTheReportedPlayersLastLine() {
        ChatMessageCache cache = new ChatMessageCache(LARGE_CAPACITY, MAX_AGE_MS);
        for (int i = 0; i < 10; i++) {
            cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "r" + i);
            for (int j = 0; j < 9; j++) cache.addMessage(SERVER, OTHER_UUID, OTHER_NAME, "o" + i + "-" + j);
        }

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertEquals(ChatMessageCache.REPORT_MAX_LINES, lines.size());
        assertTrue(lines.get(lines.size() - 1).endsWith(PLAYER_NAME + ": r9"));
    }

    @Test
    void aQuietReportedPlayerKeepsTheFollowingChatUpToTheCap() {
        ChatMessageCache cache = new ChatMessageCache(LARGE_CAPACITY, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "offence");
        for (int i = 0; i < 70; i++) cache.addMessage(SERVER, OTHER_UUID, OTHER_NAME, "o" + i);

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertEquals(ChatMessageCache.REPORT_MAX_LINES, lines.size());
        assertTrue(lines.get(0).endsWith(PLAYER_NAME + ": offence"));
    }

    @Test
    void messagesFromTwoServersStayWithinTheCap() {
        ChatMessageCache cache = new ChatMessageCache(LARGE_CAPACITY, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "a");
        for (int i = 0; i < 40; i++) cache.addMessage(SERVER, OTHER_UUID, OTHER_NAME, "lobby" + i);
        cache.addMessage("survival", PLAYER_UUID, PLAYER_NAME, "b");
        for (int i = 0; i < 40; i++) cache.addMessage("survival", OTHER_UUID, OTHER_NAME, "survival" + i);

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertEquals(ChatMessageCache.REPORT_MAX_LINES, lines.size());
        assertTrue(lines.stream().anyMatch(line -> line.endsWith(PLAYER_NAME + ": a")));
        assertTrue(lines.stream().anyMatch(line -> line.endsWith(PLAYER_NAME + ": b")));
    }

    @Test
    void longLinesAreCutToTheWireLimit() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, repeat('a', ChatMessageCache.REPORT_MAX_LINE_LENGTH + 100));

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertEquals(1, lines.size());
        assertEquals(ChatMessageCache.REPORT_MAX_LINE_LENGTH, lines.get(0).length());
    }

    @Test
    void cuttingNeverSplitsASurrogatePair() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        String prefix = "00:00:00 " + PLAYER_NAME + ": ";
        String message = repeat('a', ChatMessageCache.REPORT_MAX_LINE_LENGTH - prefix.length() - 1) + "😀tail";
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, message);

        String line = cache.getChatLogForReport(PLAYER_UUID).lines().get(0);

        assertEquals(ChatMessageCache.REPORT_MAX_LINE_LENGTH - 1, line.length());
        assertFalse(Character.isHighSurrogate(line.charAt(line.length() - 1)));
    }

    @Test
    void linesKeepTheUtcTimeShapeTheBackendParses() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "hello there");

        String line = cache.getChatLogForReport(PLAYER_UUID).lines().get(0);

        assertTrue(BACKEND_CHAT_LINE.matcher(line).matches(), line);
    }

    private static String repeat(char character, int count) {
        char[] characters = new char[count];
        Arrays.fill(characters, character);
        return new String(characters);
    }

    @Test
    void messagesOlderThanTheRetentionWindowAreDropped() throws InterruptedException {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, IMMEDIATE_EXPIRY_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "stale");
        Thread.sleep(10);

        assertTrue(cache.getChatLogForReport(PLAYER_UUID).isEmpty());
    }

    @Test
    void blankMessagesAreNotCached() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "   ");

        assertTrue(cache.getChatLogForReport(PLAYER_UUID).isEmpty());
    }

    @Test
    void messagesFromOtherServersAreExcluded() {
        ChatMessageCache cache = new ChatMessageCache(CAPACITY_BELOW_REPORT_LOOKBACK, MAX_AGE_MS);
        cache.addMessage(SERVER, PLAYER_UUID, PLAYER_NAME, "reported");
        cache.addMessage("survival", "22222222-2222-2222-2222-222222222222", "Herobrine", "unrelated");

        List<String> lines = cache.getChatLogForReport(PLAYER_UUID).lines();

        assertTrue(lines.get(lines.size() - 1).endsWith(": reported"));
        assertFalse(lines.stream().anyMatch(line -> line.contains("unrelated")));
    }

    @Test
    void aCapacityThatCouldNeverHoldAMessageIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ChatMessageCache(0, MAX_AGE_MS));
    }
}
