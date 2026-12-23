package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.support.ApplicationJson;
import java.util.List;
import org.junit.jupiter.api.Test;

class MinecraftPunishmentTypeJsonGoldenTest {
    private static final String EMPTY =
        "{\"administrative\":false,\"ban\":false,\"gameplay\":false,\"kick\":false,\"mute\":false,\"social\":false}";
    private static final String KICK =
        "{\"id\":0,\"name\":\"Kick\",\"category\":\"Administrative\",\"customizable\":false,\"ordinal\":0,\"staffDescription\":\"Kick a player.\",\"playerDescription\":\"BOOT!\",\"canBeAltBlocking\":false,\"canBeStatWiping\":false,\"appealable\":false,\"administrative\":true,\"ban\":false,\"gameplay\":false,\"kick\":true,\"mute\":false,\"social\":false}";
    private static final String PARTIAL =
        "{\"id\":7,\"name\":\"Cheating\",\"category\":\"Gameplay\",\"customizable\":true,\"ordinal\":12,\"singleSeverityPunishment\":true,\"singleSeverityPoints\":2,\"customPoints\":3,\"staffDescription\":\"s\",\"canBeAltBlocking\":true,\"canBeStatWiping\":false,\"appealable\":false,\"permanentUntilSkinChange\":true,\"permanentUntilUsernameChange\":false,\"administrative\":false,\"ban\":false,\"gameplay\":true,\"kick\":false,\"mute\":false,\"social\":false}";

    @Test
    void anEmptyTypeKeepsOnlyTheDerivedCategoryFlags() {
        assertThat(json(new PunishmentType())).isEqualTo(EMPTY);
    }

    @Test
    void theDefaultKickKeepsItsShape() {
        assertThat(json(DefaultPunishmentTypes.getAll().getFirst())).isEqualTo(KICK);
    }

    @Test
    void everyStoredFieldKeepsItsNameAndPlace() {
        PunishmentType type = PunishmentType.builder().id(7).name("Cheating").category("Gameplay").ordinal(12)
            .customizable(true).appealable(false).staffDescription("s").customPoints(3).singleSeverityPoints(2)
            .canBeAltBlocking(true).canBeStatWiping(false).permanentUntilSkinChange(true).permanentUntilUsernameChange(false)
            .singleSeverityPunishment(true).build();

        assertThat(json(type)).isEqualTo(PARTIAL);
    }

    @Test
    void theEnvelopeCarriesTheStatusAndTheTypes() {
        String envelope = ApplicationJson.MAPPER.writeValueAsString(
            new MinecraftPunishmentTypesJson(200, List.of(MinecraftPunishmentTypeJson.of(new PunishmentType()))));

        assertThat(envelope).isEqualTo("{\"status\":200,\"data\":[" + EMPTY + "]}");
    }

    private static String json(PunishmentType type) {
        return ApplicationJson.MAPPER.writeValueAsString(MinecraftPunishmentTypeJson.of(type));
    }
}
