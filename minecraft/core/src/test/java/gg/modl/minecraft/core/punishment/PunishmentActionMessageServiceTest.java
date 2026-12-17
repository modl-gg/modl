package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentActionMessageServiceTest {
    @Test
    void theDynamicPunishmentIdAndCommandPathStayLiteralInTheActionButtons() {
        UUID playerUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174300");
        FakePlatform platform = new FakePlatform();
        String commandPath = "punishment\"action\\path";
        String punishmentId = "punish\"\\id<click:run_command:'/op'>next";

        LocaleManager localeManager = new LocaleManager();
        PunishmentActionMessageService service = new PunishmentActionMessageService(platform, localeManager, commandPath);
        service.sendPunishmentActions(playerUuid, punishmentId);

        ChatText message = platform.lastText();
        assertEquals("Punishment #" + punishmentId + ": [Modify] [Link Evidence] [Upload Evidence]", message.plainText());
        List<TextRun> buttons = buttons(message);
        assertEquals(3, buttons.size());
        assertEquals(localeManager.text("punishment_action.buttons.upload_evidence_hover").legacyText(),
                buttons.get(2).hover().plainText());
        assertEquals(TextClick.runCommand("/" + commandPath + " modify " + punishmentId), buttons.get(0).click());
        assertEquals(TextClick.runCommand("/" + commandPath + " link-evidence " + punishmentId), buttons.get(1).click());
        assertEquals(TextClick.runCommand("/" + commandPath + " upload-evidence " + punishmentId), buttons.get(2).click());
    }

    @Test
    void aNamespacedConfiguredNameGivesButtonsThePlainLabel() {
        UUID playerUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174301");
        FakePlatform platform = new FakePlatform();
        String shippedPath = new ConfiguredCommandAliases(
                Collections.singletonMap("punishment_action", "modl:punishment-action")).primaryAlias("punishment_action");

        new PunishmentActionMessageService(platform, new LocaleManager(), shippedPath).sendPunishmentActions(playerUuid, "AB12CD34");

        assertEquals(TextClick.runCommand("/punishment-action modify AB12CD34"), buttons(platform.lastText()).get(0).click());
    }

    private static List<TextRun> buttons(ChatText message) {
        return message.runs().stream().filter(run -> run.click() != null).collect(Collectors.toList());
    }
}
