package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import org.junit.jupiter.api.Test;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentMessageServiceTest {
    private static final int CUSTOM_ORDINAL = 18;
    private static final String ID = "ABCD1234";
    private static final String TARGET = "Steve";

    private final LocaleManager locale = new LocaleManager();
    private final PunishmentMessageService messages =
            new PunishmentMessageService(locale, PanelUrl.of("https://panel.example.com"));

    @Test
    void aCustomMuteTypeIsAnnouncedAsAMute() {
        SimplePunishment mute = punishment(CUSTOM_ORDINAL, "MUTE");

        assertEquals(publicDefault("mute_default"), messages.formatPunishmentBroadcast(TARGET, mute).legacyText());
        assertEquals(playerDefault("mute_default"), messages.formatMuteMessage(mute, PunishmentMessageContext.SYNC).legacyText());
    }

    @Test
    void aCustomBanTypeIsAnnouncedAsABan() {
        SimplePunishment ban = punishment(CUSTOM_ORDINAL, "BAN");

        assertEquals(publicDefault("ban_default"), messages.formatPunishmentBroadcast(TARGET, ban).legacyText());
        assertEquals(playerDefault("ban_default"), messages.formatBanMessage(ban, PunishmentMessageContext.SYNC));
    }

    @Test
    void aCustomTypeWithoutAnEnforcedCategoryUsesTheGenericText() {
        SimplePunishment other = punishment(CUSTOM_ORDINAL, "OTHER");

        assertEquals(publicDefault("default"), messages.formatPunishmentBroadcast(TARGET, other).legacyText());
        assertEquals(playerDefault("default"), messages.formatKickMessage(other, PunishmentMessageContext.SYNC));
    }

    @Test
    void aTypeNamedKickOnAnotherOrdinalIsNotAnnouncedAsAKick() {
        SimplePunishment namedKick = new SimplePunishment("KICK", "OTHER", null, "", ID, "Admin", null, null,
                true, CUSTOM_ORDINAL, false);

        assertEquals(publicDefault("default"), messages.formatPunishmentBroadcast(TARGET, namedKick).legacyText());
        assertEquals(playerDefault("default"), messages.formatKickMessage(namedKick, PunishmentMessageContext.SYNC));
    }

    @Test
    void aTypeWithItsOwnTemplateKeepsIt() {
        String shown = messages.formatBanMessage(punishment(2, "BAN"), PunishmentMessageContext.SYNC);

        assertTrue(shown.contains("banned for:"), shown);
    }

    private String publicDefault(String suffix) {
        return locale.getMessage("punishments.public_notification." + suffix, mapOf("target", TARGET));
    }

    private String playerDefault(String suffix) {
        return locale.getMessage("punishments.player_notification." + suffix,
                mapOf("tense", locale.getMessage("punishment_words.tense_active"), "id", ID));
    }

    private static SimplePunishment punishment(int ordinal, String category) {
        return new SimplePunishment("Custom Type", category, null, "", ID, "Admin", null, null,
                true, ordinal, false);
    }
}
