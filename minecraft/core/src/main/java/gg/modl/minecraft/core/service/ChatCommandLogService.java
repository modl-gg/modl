package gg.modl.minecraft.core.service;

import gg.modl.minecraft.api.http.ChatLogEntry;
import gg.modl.minecraft.api.http.CommandLogEntry;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.chat.PrivateMessageMatcher;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.redaction.CredentialCommandRedactor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;

public class ChatCommandLogService {
    private static final int MAX_CONTENT_LENGTH = 512;

    private final List<ChatLogEntry> chatBuffer = new ArrayList<>();
    private final List<CommandLogEntry> commandBuffer = new ArrayList<>();
    @Setter private volatile CredentialCommandRedactor commandRedactor = CredentialCommandRedactor.builtIn();
    @Setter private volatile PrivateMessageMatcher privateMessages = PrivateMessageMatcher.NONE;
    private final CopyOnWriteArrayList<Runnable> chatLoggingListeners = new CopyOnWriteArrayList<>();
    private volatile ChatCommandLogPolicy policy = ChatCommandLogPolicy.everything();

    public void setPolicy(ChatCommandLogPolicy policy) {
        boolean loggedChat = this.policy.logsChat();
        this.policy = policy;
        if (loggedChat != policy.logsChat()) chatLoggingListeners.forEach(Runnable::run);
    }

    public Runnable onChatLoggingChanged(Runnable listener) {
        chatLoggingListeners.add(listener);
        return () -> chatLoggingListeners.remove(listener);
    }

    public void addChatMessage(String uuid, String username, String message, String server) {
        addChatMessage(uuid, username, message, server, false, Collections.<String>emptyList());
    }

    public void addChatMessage(String uuid, String username, String message, String server, boolean blocked,
                               List<String> ruleHits) {
        if (StringUtil.isBlank(message) || !policy.logsChat()) return;
        synchronized (chatBuffer) {
            chatBuffer.add(new ChatLogEntry(uuid, username, clampToContractLength(message), server, System.currentTimeMillis(),
                    blocked, ruleHits));
        }
    }

    public boolean logsChat() {
        return policy.logsChat();
    }

    public void addCommand(String uuid, String username, String command, String server) {
        if (StringUtil.isBlank(command) || !policy.logsCommand(command)) return;
        String redacted = clampToContractLength(redact(command));
        synchronized (commandBuffer) {
            commandBuffer.add(new CommandLogEntry(uuid, username, redacted, server, System.currentTimeMillis()));
        }
    }

    private String redact(String command) {
        return privateMessages.withoutText(commandRedactor.redact(command));
    }

    private static String clampToContractLength(String content) {
        if (content.length() <= MAX_CONTENT_LENGTH) return content;
        int end = Character.isHighSurrogate(content.charAt(MAX_CONTENT_LENGTH - 1))
                ? MAX_CONTENT_LENGTH - 1 : MAX_CONTENT_LENGTH;
        return content.substring(0, end);
    }

    public List<ChatLogEntry> drainChatBuffer() {
        return drain(chatBuffer);
    }

    public List<CommandLogEntry> drainCommandBuffer() {
        return drain(commandBuffer);
    }

    private static <T> List<T> drain(List<T> buffer) {
        synchronized (buffer) {
            if (buffer.isEmpty()) return listOf();
            List<T> drained = new ArrayList<>(buffer);
            buffer.clear();
            return drained;
        }
    }

    public CompletableFuture<List<ChatLogEntry>> getChatLogs(HttpClientHolder httpClientHolder, String uuid, int limit) {
        return httpClientHolder.getClient().getChatLogs(uuid, limit).thenApply(response -> {
            if (response.getEntries() == null) return listOf();
            return new ArrayList<>(response.getEntries());
        });
    }

    public CompletableFuture<List<CommandLogEntry>> getCommandLogs(HttpClientHolder httpClientHolder, String uuid, int limit) {
        return httpClientHolder.getClient().getCommandLogs(uuid, limit).thenApply(response -> {
            if (response.getEntries() == null) return listOf();
            return response.getEntries().stream()
                    .map(entry -> new CommandLogEntry(entry.getUuid(), entry.getUsername(),
                            redact(entry.getCommand()), entry.getServer(), entry.getTimestamp()))
                    .collect(Collectors.toList());
        });
    }
}
