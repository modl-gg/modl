package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.ChatLogEntry;
import gg.modl.minecraft.api.http.CommandLogEntry;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.ChatLogsResponse;
import gg.modl.minecraft.api.http.response.CommandLogsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandLogsCommandTest {
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174502");

    @Test
    void everyCommandIsShownWithTheSlashItWasTypedWith() {
        List<String> lines = commandLogLines(
                new CommandLogEntry(TARGET.toString(), "LogBot", "/login hunter2", "lobby", 3L),
                new CommandLogEntry(TARGET.toString(), "LogBot", "//wand", "survival", 2L),
                new CommandLogEntry(TARGET.toString(), "LogBot", "home base", "survival", 1L));

        assertTrue(lines.stream().anyMatch(line -> line.endsWith("LogBot: /login [REDACTED]")), lines.toString());
        assertTrue(lines.stream().anyMatch(line -> line.endsWith("LogBot: //wand")), lines.toString());
        assertTrue(lines.stream().anyMatch(line -> line.endsWith("LogBot: /home base")), lines.toString());
        assertFalse(lines.stream().anyMatch(line -> line.contains("//login")), lines.toString());
    }

    @Test
    void aLogAsLongAsItsLimitIsShownAsTheMostRecentEntries() {
        MapLocaleManager keys = new MapLocaleManager()
                .put("command_logs.footer", "{page}/{total_pages}, {total} total")
                .put("command_logs.footer_truncated", "{page}/{total_pages}, {total} most recent")
                .put("chat_logs.footer", "{page}/{total_pages}, {total} total")
                .put("chat_logs.footer_truncated", "{page}/{total_pages}, {total} most recent");

        assertEquals("1/20, 199 total", lastCommandLine(keys, 199));
        assertEquals("1/20, 200 most recent", lastCommandLine(keys, 200));
        assertEquals("1/20, 199 total", lastChatLine(keys, 199));
        assertEquals("1/20, 200 most recent", lastChatLine(keys, 200));
    }

    private static String lastCommandLine(LocaleManager locale, int entries) {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        new CommandLogsCommand(TestHttpClients.connected(logsOf(Collections.nCopies(entries,
                new CommandLogEntry(TARGET.toString(), "LogBot", "/spawn", "lobby", 1L)))),
                new ChatCommandLogService(), locale).commandLogs(actor, "LogBot", null);
        return actor.lastMessage();
    }

    private static String lastChatLine(LocaleManager locale, int entries) {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
            }

            @Override
            public CompletableFuture<ChatLogsResponse> getChatLogs(String playerUuid, int limit) {
                return CompletableFuture.completedFuture(new ChatLogsResponse(Collections.nCopies(entries,
                        new ChatLogEntry(TARGET.toString(), "LogBot", "hello", "lobby", 1L))));
            }
        };
        new ChatLogsCommand(TestHttpClients.connected(client), new ChatCommandLogService(), locale)
                .chatLogs(actor, "LogBot", null);
        return actor.lastMessage();
    }

    private static List<String> commandLogLines(CommandLogEntry... entries) {
        CommandLogsCommand command = new CommandLogsCommand(TestHttpClients.connected(logsOf(Arrays.asList(entries))),
                new ChatCommandLogService(), new LocaleManager());
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        command.commandLogs(actor, "LogBot", null);

        return actor.messages().stream()
                .map(message -> message.replaceAll("§.", ""))
                .collect(Collectors.toList());
    }

    private static FakeModlHttpClient logsOf(List<CommandLogEntry> entries) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
            }

            @Override
            public CompletableFuture<CommandLogsResponse> getCommandLogs(String playerUuid, int limit) {
                return CompletableFuture.completedFuture(new CommandLogsResponse(entries));
            }
        };
    }

    private static PlayerLookupResponse.PlayerData target() {
        return new PlayerLookupResponse.PlayerData(TARGET.toString(), "LogBot", null, null, null, null, false);
    }
}
