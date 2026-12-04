package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.CommandLogEntry;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.CommandLogsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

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

    private static List<String> commandLogLines(CommandLogEntry... entries) {
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
            }

            @Override
            public CompletableFuture<CommandLogsResponse> getCommandLogs(String playerUuid, int limit) {
                return CompletableFuture.completedFuture(new CommandLogsResponse(Arrays.asList(entries)));
            }
        };
        CommandLogsCommand command = new CommandLogsCommand(TestHttpClients.connected(client),
                new ChatCommandLogService(), new LocaleManager());
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        command.commandLogs(actor, "LogBot", null);

        return actor.messages().stream()
                .map(message -> message.replaceAll("§.", ""))
                .collect(Collectors.toList());
    }

    private static PlayerLookupResponse.PlayerData target() {
        return new PlayerLookupResponse.PlayerData(TARGET.toString(), "LogBot", null, null, null, null, null,
                null, null, null, null, null, false);
    }
}
