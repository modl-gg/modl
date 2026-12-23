package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNotificationVariablesTest {
    private static final int ORDINAL = 2;
    private static final long ISSUED_AT = 1_700_000_000_000L;

    @TempDir
    Path folder;

    private LocaleManager locale;
    private PunishmentMessageService messages;

    @BeforeEach
    void renderEveryDerivedVariable() throws IOException {
        Path overrides = folder.resolve("de_DE.yml");
        TempConfigs.write(overrides,
                "punishment_types:",
                "  ordinal_" + ORDINAL + ":",
                "    player_notification:",
                "      - \"target={target};temp={temp};issued={issued};issuer={issuer};\"");
        locale = new LocaleManager("de_DE", overrides);
        messages = new PunishmentMessageService(locale, PanelUrl.of("https://panel.example.com"));
    }

    @Test
    void theTargetIsTheLocalizedWordForThePunishedPlayer() {
        String message = messages.formatBanMessage(punishment("Admin"), PunishmentMessageContext.LOGIN).legacyText();

        assertTrue(message.contains("target=" + locale.text("punishment_words.you").legacyText() + ";"), message);
        assertTrue(message.contains("target=Du;"), message);
    }

    @Test
    void theIssuedDateTempWordAndIssuerStillRender() {
        String message = messages.formatBanMessage(punishment("Admin"), PunishmentMessageContext.LOGIN).legacyText();

        assertTrue(message.contains("temp=" + locale.text("punishment_words.permanently").legacyText() + ";"), message);
        assertTrue(message.contains("issued=" + locale.formatDate(Instant.ofEpochMilli(ISSUED_AT)).legacyText() + ";"), message);
        assertTrue(message.contains("issuer=Admin;"), message);
    }

    @Test
    void aPunishmentWithoutIssuerNamesTheStaffWord() {
        String message = messages.formatBanMessage(punishment(null), PunishmentMessageContext.LOGIN).legacyText();

        assertEquals("target=Du;temp=" + locale.text("punishment_words.permanently").legacyText()
                + ";issued=" + locale.formatDate(Instant.ofEpochMilli(ISSUED_AT)).legacyText()
                + ";issuer=" + locale.staffWord().legacyText() + ";", message);
    }

    private static SimplePunishment punishment(@Nullable String issuer) {
        return new SimplePunishment("Punishment", "BAN", null, "Griefing", "ABCD1234", issuer, ISSUED_AT, null,
                true, ORDINAL, false, true, false);
    }
}
