package gg.modl.minecraft.core.punishment;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentActionMessageServiceTest {
    @Test
    void escapesDynamicPunishmentIdAndCommandPathInActionButtons() {
        UUID playerUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174300");
        FakePlatform platform = new FakePlatform();
        String commandPath = "punishment\"action\\path";
        String punishmentId = "punish\"\\id\nnext";

        LocaleManager localeManager = new LocaleManager();
        PunishmentActionMessageService service = new PunishmentActionMessageService(platform, localeManager, commandPath);
        service.sendPunishmentActions(playerUuid, punishmentId);

        JsonArray extra = JsonParser.parseString(platform.lastJson()).getAsJsonObject().getAsJsonArray("extra");
        assertEquals("Punishment #" + punishmentId + ": ", extra.get(0).getAsJsonObject().get("text").getAsString());
        assertEquals(localeManager.getMessage("punishment_action.buttons.modify"),
                extra.get(1).getAsJsonObject().get("text").getAsString());
        assertEquals(localeManager.getMessage("punishment_action.buttons.upload_evidence_hover"),
                extra.get(5).getAsJsonObject().getAsJsonObject("hoverEvent").get("value").getAsString());
        assertCommand(extra.get(1).getAsJsonObject(), "/" + commandPath + " modify " + punishmentId);
        assertCommand(extra.get(3).getAsJsonObject(), "/" + commandPath + " link-evidence " + punishmentId);
        assertCommand(extra.get(5).getAsJsonObject(), "/" + commandPath + " upload-evidence " + punishmentId);
    }

    @Test
    void aNamespacedConfiguredNameGivesButtonsThePlainLabel() {
        UUID playerUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174301");
        FakePlatform platform = new FakePlatform();
        String shippedPath = new ConfiguredCommandAliases(
                Collections.singletonMap("punishment_action", "modl:punishment-action")).primaryAlias("punishment_action");

        new PunishmentActionMessageService(platform, new LocaleManager(), shippedPath).sendPunishmentActions(playerUuid, "AB12CD34");

        JsonArray extra = JsonParser.parseString(platform.lastJson()).getAsJsonObject().getAsJsonArray("extra");
        assertCommand(extra.get(1).getAsJsonObject(), "/punishment-action modify AB12CD34");
    }

    private static void assertCommand(JsonObject component, String command) {
        assertEquals("run_command", component.getAsJsonObject("clickEvent").get("action").getAsString());
        assertEquals(command, component.getAsJsonObject("clickEvent").get("value").getAsString());
    }
}
