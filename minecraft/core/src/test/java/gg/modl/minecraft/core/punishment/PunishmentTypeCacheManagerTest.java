package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void theConfigurableTypesLeaveOutTheAdministrativeOnes() {
        cache.update(Arrays.asList(type("Blacklist", PunishmentTypeClassifier.ORDINAL_BLACKLIST), type("Spam", SPAM_ORDINAL)));

        assertEquals(2, cache.types().size());
        assertEquals(1, cache.configurableTypes().size());
        assertEquals("Spam", cache.configurableTypes().get(0).getName());
    }

    @Test
    void knownTypesAreAnsweredWithoutARequest() {
        cache.update(Collections.singletonList(type("Spam", SPAM_ORDINAL)));

        assertEquals(cache.types(), cache.load(new FakeModlHttpClient()).join());
    }

    @Test
    void unknownTypesAreRequestedAndNotStored() {
        List<PunishmentTypesResponse.PunishmentTypeData> loaded = cache.load(answering(200)).join();

        assertEquals("Spam", loaded.get(0).getName());
        assertTrue(cache.types().isEmpty());
    }

    @Test
    void aRefusedRequestFailsTheLoad() {
        assertTrue(cache.load(answering(503)).isCompletedExceptionally());
    }

    private static ModlHttpClient answering(int status) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
                return CompletableFuture.completedFuture(
                        new PunishmentTypesResponse(Collections.singletonList(type("Spam", SPAM_ORDINAL)), status));
            }
        };
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(String name, int ordinal) {
        return new PunishmentTypesResponse.PunishmentTypeData(name, "GAMEPLAY", "", "", null, null, null, null, null,
                null, null, null, ordinal, ordinal, true, null, false);
    }
}
