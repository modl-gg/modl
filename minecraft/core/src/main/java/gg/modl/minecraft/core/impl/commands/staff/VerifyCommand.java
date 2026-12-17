package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.command.OwnAccountOnly;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.StaffNo2fa;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;
import java.util.logging.Logger;

@RequiredArgsConstructor
public class VerifyCommand {
    private static final Logger logger = Logger.getLogger(VerifyCommand.class.getName());

    private final Platform platform;
    private final LocaleManager localeManager;
    private final Staff2faService staff2faService;
    private final HttpClientHolder httpClientHolder;

    @Command("verify")
    @Description("Verify your identity for staff 2FA")
    @PlayerOnly @OwnAccountOnly @StaffNo2fa
    public void verify(CommandActor actor) {
        UUID senderUuid = actor.uniqueId();

        if (!staff2faService.isEnabled()) {
            actor.reply(localeManager.getMessage("verify.disabled"));
            return;
        }
        if (staff2faService.isAuthenticated(senderUuid)) {
            actor.reply(localeManager.getMessage("verify.already_verified"));
            return;
        }

        AbstractPlayer player = platform.getPlayer(senderUuid);
        if (player == null) {
            actor.reply(localeManager.getMessage("verify.only_players"));
            return;
        }
        String address = player.getIpAddress();
        if (address == null) {
            actor.reply(localeManager.getMessage("verify.no_address"));
            return;
        }

        httpClientHolder.getClient().generateStaff2faToken(senderUuid.toString(), address).thenAccept(response -> platform.runOnMainThread(() -> {
            actor.reply(localeManager.getMessage("verify.header"));
            actor.reply(localeManager.getMessage("verify.instructions"));

            ChatText link = localeManager.text("verify.click_here")
                    .colored(NamedColor.GREEN)
                    .decorated(Decoration.BOLD)
                    .onClick(TextClick.openUrl(response.getVerifyUrl()))
                    .withHover(localeManager.text("verify.click_here_hover"));
            platform.sendMessage(senderUuid, link);

            actor.reply(localeManager.getMessage("verify.footer"));
        })).exceptionally(ex -> {
            logger.warning("Failed to generate 2FA token for " + senderUuid + ": " + ex.getMessage());
            platform.runOnMainThread(() -> actor.reply(localeManager.getMessage("verify.error")));
            return null;
        });
    }
}
