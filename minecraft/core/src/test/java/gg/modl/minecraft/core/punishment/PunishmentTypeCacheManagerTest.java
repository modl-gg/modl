package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentTypeCacheManagerTest {
    private static final int GRIEFING_ORDINAL = 10, SPAM_ORDINAL = 11;

    private final PunishmentTypeCacheManager cache = new PunishmentTypeCacheManager();
    private final LocaleManager locale = new LocaleManager();

    @Test
    void aKnownOrdinalResolvesToItsName() {
        cache.update(Arrays.asList(type("Banner griefing", GRIEFING_ORDINAL), type("Spam", SPAM_ORDINAL)));

        assertEquals("Banner griefing", cache.getNameByOrdinal(GRIEFING_ORDINAL, locale).plainText());
        assertEquals("Spam", cache.getNameByOrdinal(SPAM_ORDINAL, locale).plainText());
    }

    @Test
    void administrativeOrdinalsHaveNamesBeforeTheTypesAreKnown() {
        assertEquals("Blacklist", cache.getNameByOrdinal(PunishmentTypeClassifier.ORDINAL_BLACKLIST, locale).plainText());
        assertEquals("Unknown", cache.getNameByOrdinal(GRIEFING_ORDINAL, locale).plainText());
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(String name, int ordinal) {
        return new PunishmentTypesResponse.PunishmentTypeData(name, "GAMEPLAY", "", "", null, null, null, null, null,
                null, null, null, ordinal, ordinal, true, VoiceScope.UNKNOWN);
    }
}
