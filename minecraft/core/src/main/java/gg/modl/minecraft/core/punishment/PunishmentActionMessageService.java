package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class PunishmentActionMessageService {
    private static final String BUTTONS_KEY = "punishment_action.buttons.";

    private final Platform platform;
    private final LocaleManager localeManager;
    private final @Nullable String commandPath;

    public PunishmentActionMessageService(Platform platform, LocaleManager localeManager, @Nullable String commandPath) {
        this.platform = platform;
        this.localeManager = localeManager;
        this.commandPath = commandPath;
    }

    public void sendPunishmentActions(UUID playerUuid, String punishmentId) {
        if (commandPath == null || commandPath.trim().isEmpty()) return;
        platform.sendMessage(playerUuid, actionButtons(commandPath, punishmentId));
    }

    private ChatText actionButtons(String path, String punishmentId) {
        ChatText space = ChatText.literal(" ");
        return localeManager.text(BUTTONS_KEY + "label", mapOf("id", punishmentId)).colored(NamedColor.YELLOW)
                .append(actionButton("modify", NamedColor.GOLD, path, "modify", punishmentId))
                .append(space)
                .append(actionButton("link_evidence", NamedColor.AQUA, path, "link-evidence", punishmentId))
                .append(space)
                .append(actionButton("upload_evidence", NamedColor.GREEN, path, "upload-evidence", punishmentId));
    }

    private ChatText actionButton(String buttonKey, NamedColor color, String path, String subcommand, String punishmentId) {
        return localeManager.text(BUTTONS_KEY + buttonKey)
                .colored(color)
                .onClick(TextClick.runCommand("/" + path + " " + subcommand + " " + punishmentId))
                .withHover(localeManager.text(BUTTONS_KEY + buttonKey + "_hover"));
    }
}
