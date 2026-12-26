package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.ChatLogEntry;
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

@Command("chatlogs") @StaffOnly
public class ChatLogsCommand extends AbstractLogCommand<ChatLogEntry> {
    private final ChatCommandLogService logService;

    public ChatLogsCommand(HttpClientHolder httpClientHolder, ChatCommandLogService logService, LocaleManager localeManager) {
        super(httpClientHolder, localeManager);
        this.logService = logService;
    }

    @Description("View recent chat messages for a player")
    @RequiresPermission(Permissions.CHAT_LOGS)
    public void chatLogs(CommandActor actor, @Named("player") String playerQuery, @Optional @Nullable String pageArg) {
        if (pageArg == null) pageArg = "1";
        execute(actor, playerQuery, pageArg);
    }

    @Override protected String localePrefix() { return "chat_logs"; }

    @Override
    protected CompletableFuture<List<ChatLogEntry>> fetchEntries(String uuid) {
        return logService.getChatLogs(httpClientHolder, uuid, MAX_ENTRIES);
    }

    @Override protected long getTimestamp(ChatLogEntry entry) { return entry.getTimestamp(); }
    @Override protected String getServer(ChatLogEntry entry) { return entry.getServer(); }

    @Override
    protected Map<String, Object> entryPlaceholders(ChatLogEntry entry, String playerName, Object timestamp, Object server) {
        return mapOf("timestamp", timestamp, "server", server);
    }

    @Override
    protected Map<String, String> entryPlayerText(ChatLogEntry entry) {
        return mapOf("message", entry.getMessage() != null ? entry.getMessage() : "");
    }
}
