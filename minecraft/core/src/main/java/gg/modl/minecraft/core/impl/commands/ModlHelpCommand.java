package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Default;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.exception.InvalidHelpPageException;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.Pagination;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.util.Permissions;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor @Command("modl")
public class ModlHelpCommand {
    private static final int ENTRIES_PER_PAGE = 8;

    private final Cache cache;
    private final LocaleManager localeManager;

    @Description("")
    public void showHelp(CommandActor actor) {
        ChatTextActor.reply(actor, localeManager.text("help.version_header", mapOf("version", PluginInfo.VERSION)));
        ChatTextActor.reply(actor, localeManager.text("help.version_footer"));
    }

    @Subcommand("help")
    @Description("Show available modl commands")
    public void help(CommandActor actor, @Default("1") int page) {
        displayHelp(actor, page);
    }

    private void displayHelp(CommandActor actor, int page) {
        CommandOrigin origin = CommandOrigin.of(actor);
        boolean isConsole = origin.actsAsConsole();
        UUID senderUuid = origin.actingPlayer();
        boolean isStaff = senderUuid != null && PermissionUtil.isStaff(senderUuid, cache);
        boolean isAdmin = senderUuid != null && cache.hasPermission(senderUuid, Permissions.ADMIN);

        List<HelpEntry> entries = new ArrayList<>();

        addEntry(entries, "player_commands.iammuted");
        addEntry(entries, "player_commands.standing");
        addEntry(entries, "player_commands.report");
        addEntry(entries, "player_commands.chatreport");
        addEntry(entries, "player_commands.claimticket");
        addEntry(entries, "player_commands.apply");
        addEntry(entries, "player_commands.bugreport");
        addEntry(entries, "player_commands.support");
        addEntry(entries, "player_commands.link");
        if (isStaff) addEntry(entries, "player_commands.panel");

        if (isStaff || isConsole) {
            addEntry(entries, "staff_commands.staffmenu");
            if (isConsole || (senderUuid != null && PermissionUtil.canViewPlayers(senderUuid, cache))) {
                addEntry(entries, "staff_commands.inspect");
                addEntry(entries, "staff_commands.history");
                addEntry(entries, "staff_commands.notes");
                addEntry(entries, "staff_commands.alts");
            }
            if (visibleWith(origin, Permissions.TICKET_VIEW_ALL)) {
                addEntry(entries, "staff_commands.reports");
            }
            addEntry(entries, "staff_commands.punish");

            if (visibleWith(origin, Permissions.PUNISHMENT_APPLY_MANUAL_BAN)) {
                addEntry(entries, "staff_commands.ban");
            }

            if (visibleWith(origin, Permissions.PUNISHMENT_APPLY_MANUAL_MUTE)) {
                addEntry(entries, "staff_commands.mute");
            }

            if (visibleWith(origin, Permissions.PUNISHMENT_APPLY_KICK)) {
                addEntry(entries, "staff_commands.kick");
            }

            if (visibleWith(origin, Permissions.PUNISHMENT_APPLY_BLACKLIST)) {
                addEntry(entries, "staff_commands.blacklist");
            }

            if (visibleWith(origin, Permissions.PUNISHMENT_MODIFY_PARDON)) {
                addEntry(entries, "staff_commands.pardon");
                addEntry(entries, "staff_commands.unban");
                addEntry(entries, "staff_commands.unmute");
            }

            addEntry(entries, "staff_commands.replay");

            if (visibleWith(origin, Permissions.VOICE_CAPTURE)) {
                addEntry(entries, "staff_commands.voiceclip_status");
                addEntry(entries, "staff_commands.voiceclip_capture");
                addEntry(entries, "staff_commands.voiceclip_attach");
            }

            if (visibleWith(origin, Permissions.VOICE_WATCH)) {
                addEntry(entries, "staff_commands.watchplayer");
            }

            if (isAdmin || isConsole) {
                addEntry(entries, "staff_commands.modl_reload");
            }

            if (origin.isLocalConsole()) {
                addEntry(entries, "staff_commands.modl_import");
                addEntry(entries, "staff_commands.modl_status");
            }
        }

        Pagination.Page pg = Pagination.paginate(entries, ENTRIES_PER_PAGE, page);
        if (pg.getPage() != page)
            throw new InvalidHelpPageException(Collections.emptyList(), page, ENTRIES_PER_PAGE, pg.getTotalPages());

        ChatTextActor.reply(actor, ChatText.empty());
        ChatTextActor.reply(actor, localeManager.text("help.header", mapOf(
                "version", PluginInfo.VERSION,
                "page", String.valueOf(pg.getPage()),
                "total_pages", String.valueOf(pg.getTotalPages())
        )));

        for (int i = pg.getStart(); i < pg.getEnd(); i++) {
            HelpEntry entry = entries.get(i);
            ChatTextActor.reply(actor, localeManager.text("help.entry", mapOf(
                    "command", entry.getCommand(),
                    "description", entry.getDescription()
            )));
        }

        if (pg.hasNextPage())
            ChatTextActor.reply(actor, localeManager.text("help.footer", mapOf(
                    "page", String.valueOf(pg.getPage()),
                    "total_pages", String.valueOf(pg.getTotalPages()),
                    "next_page", String.valueOf(pg.getPage() + 1)
            )));
        ChatTextActor.reply(actor, ChatText.empty());
    }

    private boolean visibleWith(CommandOrigin origin, String permission) {
        @Nullable UUID player = origin.actingPlayer();
        return origin.actsAsConsole() || (player != null && cache.hasPermission(player, permission));
    }

    private void addEntry(List<HelpEntry> entries, String localeKey) {
        String usageKey = "help." + localeKey + ".usage";
        if (!localeManager.hasMessage(usageKey)) return;
        ChatText usage = localeManager.verbatim(usageKey);
        if (usage.isEmpty()) return;
        ChatText description = localeManager.text("help." + localeKey + ".description");
        entries.add(new HelpEntry(usage, description));
    }

    @Value
    private static class HelpEntry {
        ChatText command;
        ChatText description;
    }
}
