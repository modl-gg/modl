package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentTypeCacheManagerTest {
    private static final int GRIEFING_ORDINAL = 10, SPAM_ORDINAL = 11;

    private final PunishmentTypeCacheManager cache = new PunishmentTypeCacheManager();

    @Test
    void aKnownOrdinalResolvesToItsName() {
        cache.update(Arrays.asList(type("Banner griefing", GRIEFING_ORDINAL), type("Spam", SPAM_ORDINAL)));

        assertEquals("Banner griefing", cache.getNameByOrdinal(GRIEFING_ORDINAL));
        assertEquals("Spam", cache.getNameByOrdinal(SPAM_ORDINAL));
    }

    @Test
    void administrativeOrdinalsHaveNamesBeforeTheTypesAreKnown() {
        assertEquals("Blacklist", cache.getNameByOrdinal(PunishmentTypeClassifier.ORDINAL_BLACKLIST));
        assertEquals("Unknown", cache.getNameByOrdinal(GRIEFING_ORDINAL));
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(String name, int ordinal) {
        return new PunishmentTypesResponse.PunishmentTypeData(name, "GAMEPLAY", "", "", null, null, null, null, null,
                null, null, null, ordinal, ordinal, true);
    }
}
