package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.core.locale.LocaleManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentKindTextTest {
    private final LocaleManager german = new LocaleManager("de_DE");

    @Test
    void theUnknownKindOfAPreviewIsTheLocaleUnknownWord() {
        assertEquals("Unbekannt", german.unknownWord().plainText());
        assertEquals(german.unknownWord().plainText(), PunishmentKindText.ofWord(german, "unknown").plainText());
        assertEquals(german.unknownWord().plainText(), PunishmentKindText.ofWord(german, " ").plainText());
        assertEquals(german.unknownWord().plainText(), PunishmentKindText.ofWord(german, null).plainText());
    }

    @Test
    void aStoredBanIsStillCalledABanAfterItsTypeBecameAMute() {
        Punishment stored = Punishment.builder().typeOrdinal(1).category(EnforcementCategory.BAN).build();

        assertEquals(german.text("menus.punishment_kind.ban").plainText(), PunishmentKindText.kindOf(german, stored).plainText());
    }

    @Test
    void aKindOfAPreviewIsTranslated() {
        assertEquals(german.text("menus.punishment_kind.ban").plainText(), PunishmentKindText.ofWord(german, "BAN").plainText());
        assertEquals(german.text("menus.punishment_kind.mute").plainText(), PunishmentKindText.ofWord(german, "mute").plainText());
        assertEquals(german.text("menus.punishment_kind.kick").plainText(), PunishmentKindText.ofWord(german, "kick").plainText());
    }

    @Test
    void aWordThatIsNoKindOfAPreviewIsUnknown() {
        assertEquals(german.unknownWord().plainText(), PunishmentKindText.ofWord(german, "details").plainText());
        assertEquals(german.unknownWord().plainText(), PunishmentKindText.ofWord(german, "warning").plainText());
    }
}
