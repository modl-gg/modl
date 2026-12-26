package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.CommandLogEntry;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.util.Permissions;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@Command("commandlogs") @StaffOnly
public class CommandLogsCommand extends AbstractLogCommand<CommandLogEntry> {
    private final ChatCommandLogService logService;

    public CommandLogsCommand(HttpClientHolder httpClientHolder, ChatCommandLogService logService, LocaleManager localeManager) {
        super(httpClientHolder, localeManager);
        this.logService = logService;
    }

    @Description("View recent commands for a player")
    @RequiresPermission(Permissions.COMMAND_LOGS)
    public void commandLogs(CommandActor actor, @Named("player") String playerQuery, @Optional @Nullable String pageArg) {
        if (pageArg == null) pageArg = "1";
        execute(actor, playerQuery, pageArg);
    }

    @Override protected String localePrefix() { return "command_logs"; }

    @Override
    protected CompletableFuture<List<CommandLogEntry>> fetchEntries(String uuid) {
        return logService.getCommandLogs(httpClientHolder, uuid, MAX_ENTRIES);
    }

    @Override protected long getTimestamp(CommandLogEntry entry) { return entry.getTimestamp(); }
    @Override protected String getServer(CommandLogEntry entry) { return entry.getServer(); }

    @Override
    protected Map<String, Object> entryPlaceholders(CommandLogEntry entry,
                                                    String playerName, Object timestamp, Object server) {
        return mapOf("timestamp", timestamp, "player", playerName, "server", server);
    }

    @Override
    protected Map<String, String> entryPlayerText(CommandLogEntry entry) {
        return mapOf("command", withoutLeadingSlash(entry.getCommand()));
    }

    private static String withoutLeadingSlash(@Nullable String command) {
        if (command == null) return "";
        return command.startsWith("/") ? command.substring(1) : command;
    }
}
