package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.CommandAccessPolicy;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.minecraft.core.impl.commands.player.ApplyCommand;
import gg.modl.minecraft.core.impl.commands.player.BugReportCommand;
import gg.modl.minecraft.core.impl.commands.player.ChatReportCommand;
import gg.modl.minecraft.core.impl.commands.player.ClaimTicketCommand;
import gg.modl.minecraft.core.impl.commands.player.HackReportCommand;
import gg.modl.minecraft.core.impl.commands.player.IAmMutedCommand;
import gg.modl.minecraft.core.impl.commands.player.ReportCommand;
import gg.modl.minecraft.core.impl.commands.player.StandingCommand;
import gg.modl.minecraft.core.impl.commands.player.SupportCommand;
import gg.modl.minecraft.core.impl.commands.staff.AltsCommand;
import gg.modl.minecraft.core.impl.commands.staff.ChatCommand;
import gg.modl.minecraft.core.impl.commands.staff.ChatLogsCommand;
import gg.modl.minecraft.core.impl.commands.staff.CommandLogsCommand;
import gg.modl.minecraft.core.impl.commands.staff.FreezeCommand;
import gg.modl.minecraft.core.impl.commands.staff.HistoryCommand;
import gg.modl.minecraft.core.impl.commands.staff.InspectCommand;
import gg.modl.minecraft.core.impl.commands.staff.InterceptNetworkChatCommand;
import gg.modl.minecraft.core.impl.commands.staff.LocalChatCommand;
import gg.modl.minecraft.core.impl.commands.staff.ModlImportCommand;
import gg.modl.minecraft.core.impl.commands.staff.ModlReloadCommand;
import gg.modl.minecraft.core.impl.commands.staff.ModlStatusCommand;
import gg.modl.minecraft.core.impl.commands.staff.NotesCommand;
import gg.modl.minecraft.core.impl.commands.staff.ReplayCommand;
import gg.modl.minecraft.core.impl.commands.staff.ReportsCommand;
import gg.modl.minecraft.core.impl.commands.staff.StaffChatCommand;
import gg.modl.minecraft.core.impl.commands.staff.StaffCommand;
import gg.modl.minecraft.core.impl.commands.staff.StaffListCommand;
import gg.modl.minecraft.core.impl.commands.staff.StaffModeCommand;
import gg.modl.minecraft.core.impl.commands.staff.TargetCommand;
import gg.modl.minecraft.core.impl.commands.staff.VanishCommand;
import gg.modl.minecraft.core.impl.commands.staff.VerifyCommand;
import gg.modl.minecraft.core.impl.commands.staff.VoiceClipCommand;
import gg.modl.minecraft.core.impl.commands.staff.WatchPlayerCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.BanCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.BlacklistCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.KickCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.MuteCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.PardonCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.PunishCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.UnbanCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.UnmuteCommand;
import gg.modl.minecraft.core.impl.commands.staff.punishments.WarnCommand;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Pagination;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Default;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.command.ExecutableCommand;
import revxrsal.commands.exception.InvalidHelpPageException;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor @Command(ModlHelpCommand.ALIAS_KEY)
public class ModlHelpCommand {
    public static final String ALIAS_KEY = "modl";

    private static final int ENTRIES_PER_PAGE = 8;

    private static final Entry PANEL_LOGIN = new Entry(ALIAS_KEY, "player_commands.panel", ModlPanelCommand.class, "panel");
    private static final Entry PUNISH = new Entry("punish", "staff_commands.punish", PunishCommand.class);

    static final List<Entry> ENTRIES = Collections.unmodifiableList(Arrays.asList(
            new Entry("iammuted", "player_commands.iammuted", IAmMutedCommand.class),
            new Entry("standing", "player_commands.standing", StandingCommand.class),
            new Entry("report", "player_commands.report", ReportCommand.class),
            new Entry("chatreport", "player_commands.chatreport", ChatReportCommand.class),
            new Entry("hackreport", "player_commands.hackreport", HackReportCommand.class),
            new Entry("tclaim", "player_commands.claimticket", ClaimTicketCommand.class),
            new Entry("apply", "player_commands.apply", ApplyCommand.class),
            new Entry("bugreport", "player_commands.bugreport", BugReportCommand.class),
            new Entry("support", "player_commands.support", SupportCommand.class),
            new Entry(ALIAS_KEY, "player_commands.link", ModlPanelCommand.class, "link"),
            PANEL_LOGIN,
            new Entry("staffmenu", "staff_commands.staffmenu", StaffCommand.class),
            new Entry("stafflist", "staff_commands.stafflist", StaffListCommand.class),
            new Entry("verify", "staff_commands.verify", VerifyCommand.class),
            new Entry("inspect", "staff_commands.inspect", InspectCommand.class),
            new Entry("history", "staff_commands.history", HistoryCommand.class),
            new Entry("notes", "staff_commands.notes", NotesCommand.class),
            new Entry("alts", "staff_commands.alts", AltsCommand.class),
            new Entry("reports", "staff_commands.reports", ReportsCommand.class),
            PUNISH,
            new Entry("ban", "staff_commands.ban", BanCommand.class),
            new Entry("mute", "staff_commands.mute", MuteCommand.class),
            new Entry("kick", "staff_commands.kick", KickCommand.class),
            new Entry("blacklist", "staff_commands.blacklist", BlacklistCommand.class),
            new Entry("warn", "staff_commands.warn", WarnCommand.class),
            new Entry("pardon", "staff_commands.pardon", PardonCommand.class),
            new Entry("unban", "staff_commands.unban", UnbanCommand.class),
            new Entry("unmute", "staff_commands.unmute", UnmuteCommand.class),
            new Entry("staffchat", "staff_commands.staffchat", StaffChatCommand.class),
            new Entry("localchat", "staff_commands.localchat", LocalChatCommand.class),
            new Entry("chat", "staff_commands.chat", ChatCommand.class),
            new Entry("chatlogs", "staff_commands.chatlogs", ChatLogsCommand.class),
            new Entry("commandlogs", "staff_commands.commandlogs", CommandLogsCommand.class),
            new Entry("interceptnetworkchat", "staff_commands.interceptnetworkchat", InterceptNetworkChatCommand.class),
            new Entry("staffmode", "staff_commands.staffmode", StaffModeCommand.class),
            new Entry("vanish", "staff_commands.vanish", VanishCommand.class),
            new Entry("target", "staff_commands.target", TargetCommand.class),
            new Entry("freeze", "staff_commands.freeze", FreezeCommand.class),
            new Entry("replay", "staff_commands.replay", ReplayCommand.class, "status"),
            new Entry(VoiceClipCommand.ALIAS_KEY, "staff_commands.voiceclip_status", VoiceClipCommand.class, "status"),
            new Entry(VoiceClipCommand.ALIAS_KEY, "staff_commands.voiceclip_capture", VoiceClipCommand.class, "capture"),
            new Entry(VoiceClipCommand.ALIAS_KEY, "staff_commands.voiceclip_attach", VoiceClipCommand.class, "attach"),
            new Entry(WatchPlayerCommand.ALIAS_KEY, "staff_commands.watchplayer", WatchPlayerCommand.class),
            new Entry(ALIAS_KEY, "staff_commands.modl_reload", ModlReloadCommand.class),
            new Entry(ALIAS_KEY, "staff_commands.modl_import", ModlImportCommand.class),
            new Entry(ALIAS_KEY, "staff_commands.modl_status", ModlStatusCommand.class)));

    private final CommandAccessPolicy accessPolicy;
    private final Lamp<?> lamp;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final ConfiguredCommandAliases aliases;
    private final PunishmentTypeCacheManager punishmentTypes;

    @Description("")
    public void showHelp(CommandActor actor) {
        ChatTextActor.reply(actor, localeManager.text("help.version_header", mapOf("version", PluginInfo.VERSION)));
        ChatTextActor.reply(actor, localeManager.text("help.version_footer", mapOf("command", aliases.nameOf(ALIAS_KEY))));
    }

    @Subcommand("help")
    @Description("Show available modl commands")
    public void help(CommandActor actor, @Default("1") int page) {
        displayHelp(actor, page);
    }

    private void displayHelp(CommandActor actor, int page) {
        List<HelpLine> lines = new ArrayList<>();
        for (Entry entry : ENTRIES) {
            HelpLine line = describe(entry);
            if (line != null && isUsableBy(entry, actor)) lines.add(line);
        }

        Pagination.Page pg = Pagination.paginate(lines, ENTRIES_PER_PAGE, page);
        if (pg.getPage() != page)
            throw new InvalidHelpPageException(Collections.emptyList(), page, ENTRIES_PER_PAGE, pg.getTotalPages());

        ChatTextActor.reply(actor, ChatText.empty());
        ChatTextActor.reply(actor, localeManager.text("help.header", mapOf(
                "version", PluginInfo.VERSION,
                "page", String.valueOf(pg.getPage()),
                "total_pages", String.valueOf(pg.getTotalPages())
        )));

        for (HelpLine line : lines.subList(pg.getStart(), pg.getEnd())) {
            ChatTextActor.reply(actor, localeManager.text("help.entry", mapOf(
                    "command", line.getUsage(),
                    "description", line.getDescription()
            )));
        }

        if (pg.hasNextPage())
            ChatTextActor.reply(actor, localeManager.text("help.footer", mapOf(
                    "command", aliases.nameOf(ALIAS_KEY),
                    "page", String.valueOf(pg.getPage()),
                    "total_pages", String.valueOf(pg.getTotalPages()),
                    "next_page", String.valueOf(pg.getPage() + 1)
            )));
        ChatTextActor.reply(actor, ChatText.empty());
    }

    private boolean isUsableBy(Entry entry, CommandActor actor) {
        if (entry == PANEL_LOGIN && !PermissionUtil.isStaff(actor, cache)) return false;
        if (entry == PUNISH && !mayApplyAType(actor)) return false;
        for (ExecutableCommand<?> command : lamp.registry()) {
            if (entry.describes(command) && accessPolicy.permits(command.annotations(), actor)) return true;
        }
        return false;
    }

    private boolean mayApplyAType(CommandActor actor) {
        CommandOrigin origin = CommandOrigin.of(actor);
        if (origin.actsAsConsole()) return true;
        UUID player = origin.actingPlayer();
        if (player == null) return false;
        for (PunishmentTypeData type : punishmentTypes.configurableTypes()) {
            if (cache.hasPermission(player, PermissionUtil.punishmentApplyPermission(type.getOrdinal()))) return true;
        }
        return false;
    }

    private @Nullable HelpLine describe(Entry entry) {
        if (!aliases.isEnabled(entry.getAliasKey())) return null;
        String usageKey = "help." + entry.getLocaleKey() + ".usage";
        if (!localeManager.hasMessage(usageKey)) return null;
        ChatText usage = localeManager.verbatim(usageKey).withValues(mapOf("command", aliases.nameOf(entry.getAliasKey())));
        if (usage.isEmpty()) return null;
        return new HelpLine(usage, localeManager.text("help." + entry.getLocaleKey() + ".description"));
    }

    @Value
    static class Entry {
        String aliasKey;
        String localeKey;
        Class<?> command;
        @Nullable String method;

        private Entry(String aliasKey, String localeKey, Class<?> command) {
            this(aliasKey, localeKey, command, null);
        }

        private Entry(String aliasKey, String localeKey, Class<?> command, @Nullable String method) {
            this.aliasKey = aliasKey;
            this.localeKey = localeKey;
            this.command = command;
            this.method = method;
        }

        boolean describes(ExecutableCommand<?> registered) {
            Method handler = registered.function().method();
            return handler.getDeclaringClass() == command && (method == null || handler.getName().equals(method));
        }
    }

    @Value
    private static class HelpLine {
        ChatText usage;
        ChatText description;
    }
}
