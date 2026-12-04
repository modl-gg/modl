package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.util.StringUtil;
import lombok.Value;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.stream.Collectors;

public class ChatMessageCache {
    public static final int REPORT_MAX_LINES = 50, REPORT_MAX_LINE_LENGTH = 512;
    private static final DateTimeFormatter REPORT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final int DEFAULT_MAX_MESSAGES = 100, REPORT_LOOKBACK_MESSAGES = 10, REPORT_FALLBACK_SECONDS = 120;
    private static final int REPORT_WINDOW_SECONDS = 120;
    private static final long DEFAULT_MAX_AGE_MS = 600_000, CLEANUP_INTERVAL_MS = 30_000;

    private final Map<String, LinkedBlockingDeque<ChatMessage>> serverMessages = new ConcurrentHashMap<>();
    private final int maxMessagesPerServer;
    private final long maxMessageAge;
    private volatile long lastCleanupTime = 0;

    public ChatMessageCache() {
        this(DEFAULT_MAX_MESSAGES, DEFAULT_MAX_AGE_MS);
    }

    public ChatMessageCache(int maxMessagesPerServer, long maxMessageAge) {
        if (maxMessagesPerServer < 1) {
            throw new IllegalArgumentException(
                    "maxMessagesPerServer must be at least 1 but was " + maxMessagesPerServer);
        }
        this.maxMessagesPerServer = maxMessagesPerServer;
        this.maxMessageAge = maxMessageAge;
    }

    public void addMessage(String serverName, String playerUuid, String playerName, String message) {
        if (StringUtil.isBlank(message)) return;
        LinkedBlockingDeque<ChatMessage> queue =
                serverMessages.computeIfAbsent(serverName, k -> new LinkedBlockingDeque<>(maxMessagesPerServer));
        ChatMessage entry = new ChatMessage(playerUuid, playerName, message, serverName, Instant.now());
        while (!queue.offerLast(entry)) queue.pollFirst();

        long now = System.currentTimeMillis();
        if (now - lastCleanupTime > CLEANUP_INTERVAL_MS) {
            lastCleanupTime = now;
            serverMessages.values().forEach(this::cleanupOldMessages);
        }
    }

    public ReportChatLog getChatLogForReport(String reportedPlayerUuid) {
        List<ChatMessage> allMessages = collectMessagesForReportedPlayer(reportedPlayerUuid);
        if (allMessages.isEmpty()) return ReportChatLog.empty();

        Instant startTimestamp = determineReportStartTimestamp(allMessages, reportedPlayerUuid);

        List<ChatMessage> relevantMessages = allMessages.stream()
                .filter(msg -> !msg.getTimestamp().isBefore(startTimestamp))
                .sorted(Comparator.comparing(ChatMessage::getTimestamp))
                .collect(Collectors.toList());

        if (relevantMessages.isEmpty()) return ReportChatLog.empty();

        int anchor = lastIndexOfPlayer(relevantMessages, reportedPlayerUuid);
        int from = Math.max(0, anchor + 1 - REPORT_MAX_LINES);
        int to = Math.min(relevantMessages.size(), from + REPORT_MAX_LINES);

        List<String> lines = new ArrayList<>(to - from);
        for (ChatMessage msg : relevantMessages.subList(from, to)) lines.add(reportLine(msg));
        return ReportChatLog.of(lines);
    }

    private static int lastIndexOfPlayer(List<ChatMessage> messages, String playerUuid) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getPlayerUuid().equals(playerUuid)) return i;
        }
        return messages.size() - 1;
    }

    private static String reportLine(ChatMessage msg) {
        String line = REPORT_TIME_FORMAT.format(msg.getTimestamp()) + " " + msg.getPlayerName() + ": " + msg.getMessage();
        if (line.length() <= REPORT_MAX_LINE_LENGTH) return line;
        int end = REPORT_MAX_LINE_LENGTH;
        if (Character.isHighSurrogate(line.charAt(end - 1))) end--;
        return line.substring(0, end);
    }

    private List<ChatMessage> collectMessagesForReportedPlayer(String reportedPlayerUuid) {
        List<ChatMessage> allMessages = new ArrayList<>();
        for (LinkedBlockingDeque<ChatMessage> queue : serverMessages.values()) {
            boolean containsReported = queue.stream()
                    .anyMatch(msg -> msg.getPlayerUuid().equals(reportedPlayerUuid));
            if (!containsReported) continue;

            cleanupOldMessages(queue);
            allMessages.addAll(queue);
        }
        return allMessages;
    }

    private Instant determineReportStartTimestamp(List<ChatMessage> allMessages, String reportedPlayerUuid) {
        List<ChatMessage> reportedMessages = allMessages.stream()
                .filter(msg -> msg.getPlayerUuid().equals(reportedPlayerUuid))
                .sorted(Comparator.comparing(ChatMessage::getTimestamp))
                .collect(Collectors.toList());

        if (reportedMessages.isEmpty()) {
            return Instant.now().minusSeconds(REPORT_FALLBACK_SECONDS);
        }

        Instant lastReported = reportedMessages.get(reportedMessages.size() - 1).getTimestamp();
        Instant timeFloor = lastReported.minusSeconds(REPORT_WINDOW_SECONDS);

        int startIndex = Math.max(0, reportedMessages.size() - REPORT_LOOKBACK_MESSAGES);
        Instant countFloor = reportedMessages.get(startIndex).getTimestamp();

        return laterOf(timeFloor, countFloor);
    }

    private static Instant laterOf(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private void cleanupOldMessages(LinkedBlockingDeque<ChatMessage> queue) {
        Instant cutoff = Instant.now().minusMillis(maxMessageAge);
        queue.removeIf(message -> message.getTimestamp().isBefore(cutoff));
    }

    @Value
    public static class ChatMessage {
        String playerUuid, playerName, message, serverName;
        Instant timestamp;
    }
}
