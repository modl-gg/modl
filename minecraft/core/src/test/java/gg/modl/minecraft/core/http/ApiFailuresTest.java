package gg.modl.minecraft.core.http;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.update.version.CompatibilityHeaders;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiFailuresTest {
    private static final String BACKEND_TEXT = "You do not have permission to dismiss this report";

    private final MapLocaleManager locale = new MapLocaleManager()
            .put("general.no_permission", "No permission")
            .put("api_errors.panel_unavailable", "Panel restarting")
            .put("menus.common.dismiss_report_failed", "Could not dismiss: {error}")
            .put(ApiFailures.SHORTENING_NEEDS_PARDON_KEY, "Shortening needs pardon")
            .put(ApiFailures.DATABASE_MOVING_KEY, "Moving")
            .put(ApiFailures.MOJANG_UNAVAILABLE_KEY, "Mojang does not answer")
            .put(ApiFailures.PUNISHMENT_ENDED_KEY, "Already ended")
            .put(ApiFailures.NOTE_LIMIT_KEY, "Too many notes");

    @Test
    void aRefusedRequestShowsTheLocalizedPermissionMessageInsteadOfTheBackendText() {
        assertEquals("No permission", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new ApiClientException(403, BACKEND_TEXT))).plainText());
        assertEquals("No permission", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new ApiClientException(403, BACKEND_TEXT)).plainText());
    }

    @Test
    void anUnavailablePanelShowsTheRestartingMessage() {
        assertEquals("Panel restarting", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new PanelUnavailableException("/v1/reports", 503, "down"))).plainText());
    }

    @Test
    void aPausedDatabaseSaysThatModlIsMoving() {
        assertEquals("Moving", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new PanelUnavailableException("/v1/reports", 503, "down", ApiFailures.DATABASE_MOVING))).plainText());
    }

    @Test
    void anUnavailablePanelNamesMojangOnlyWhenItsCodeSaysSo() {
        assertEquals("Mojang does not answer", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new PanelUnavailableException("/v3/minecraft/players/lookup", 503, "down", ApiFailures.MOJANG_UNAVAILABLE)).plainText());
        assertEquals("Panel restarting", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new PanelUnavailableException("/v3/minecraft/players/lookup", 503, "down", "SOMETHING_NEW")).plainText());
    }

    @Test
    void aStaffMemberOverTheNoteLimitIsToldSo() {
        assertEquals("Too many notes", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new ApiClientException(429, BACKEND_TEXT, ApiFailures.NOTE_LIMIT))).plainText());
    }

    @Test
    void aPunishmentThatAlreadyEndedSaysSo() {
        assertEquals("Already ended", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new ApiClientException(409, "ended", ApiFailures.PUNISHMENT_ENDED))).plainText());
    }

    @Test
    void aVersionRefusalAndARejectedKeyAreRefusalsOfTheWholeBackend() {
        assertTrue(ApiFailures.isBackendRefusal(new ApiClientException(409, "other version",
                CompatibilityHeaders.VERSION_MISMATCH_CODE)));
        assertTrue(ApiFailures.isBackendRefusal(new ApiClientException(401, "key rejected")));
        assertFalse(ApiFailures.isBackendRefusal(new ApiClientException(403, BACKEND_TEXT)));
        assertFalse(ApiFailures.isBackendRefusal(new ApiClientException(409, "ended", ApiFailures.PUNISHMENT_ENDED)));
        assertFalse(ApiFailures.isBackendRefusal(new PanelUnavailableException("/v1/reports", 503, "down")));
    }

    @Test
    void otherFailuresUseTheGivenKeyWithTheSanitizedMessage() {
        assertEquals("Could not dismiss: Report is already closed", ApiFailures.describe(locale,
                "menus.common.dismiss_report_failed",
                new CompletionException(new ApiClientException(409, "Report is already closed"))).plainText());
    }

    @Test
    void aShorteningRefusalExplainsWhyInsteadOfTheGenericPermissionMessage() {
        assertEquals("Shortening needs pardon", ApiFailures.describe(locale, "menus.common.dismiss_report_failed",
                new CompletionException(new ApiClientException(403, BACKEND_TEXT, ApiFailures.SHORTENING_NEEDS_PARDON))).plainText());
    }
}
