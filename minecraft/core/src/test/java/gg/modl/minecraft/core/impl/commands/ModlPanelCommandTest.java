package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.util.ApiFailures;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModlPanelCommandTest {
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("panel_account.link_invalid_code", "Invalid code")
            .put("panel_account.login_not_online", "Not online")
            .put("panel_account.link_error", "Could not link")
            .put("panel_account.login_error", "Could not create link")
            .put("general.no_permission", "No permission")
            .put(ApiFailures.PANEL_UNAVAILABLE_KEY, "Panel restarting")
            .put(ApiFailures.DATABASE_MOVING_KEY, "Moving");

    @Test
    void roundsLoginLinkExpiryUpToWholeMinutes() {
        assertEquals(2, ModlPanelCommand.expiryMinutes(120));
        assertEquals(2, ModlPanelCommand.expiryMinutes(61));
        assertEquals(1, ModlPanelCommand.expiryMinutes(0));
    }

    @Test
    void mapsLinkFailuresToMessagesByCode() {
        assertEquals("panel_account.link_invalid_code", ModlPanelCommand.linkFailureKey(400, "PANEL_LINK_CODE_INVALID"));
        assertEquals("panel_account.link_already_linked", ModlPanelCommand.linkFailureKey(409, "PANEL_LINK_ALREADY_LINKED"));
        assertEquals("panel_account.rate_limited", ModlPanelCommand.linkFailureKey(429, "RATE_LIMITED"));
        assertNull(ModlPanelCommand.linkFailureKey(400, "INVALID_ARGUMENT"));
        assertNull(ModlPanelCommand.linkFailureKey(409, "CONFLICT"));
    }

    @Test
    void mapsLinkFailuresWithoutACodeByStatus() {
        assertEquals("panel_account.link_invalid_code", ModlPanelCommand.linkFailureKey(400, null));
        assertEquals("panel_account.rate_limited", ModlPanelCommand.linkFailureKey(429, null));
        assertEquals("panel_account.link_already_linked", ModlPanelCommand.linkFailureKey(409, null));
        assertNull(ModlPanelCommand.linkFailureKey(0, null));
    }

    @Test
    void mapsLoginLinkFailuresToMessagesByCode() {
        assertEquals("panel_account.login_not_linked", ModlPanelCommand.loginFailureKey(404, "PANEL_LINK_NOT_LINKED"));
        assertEquals("panel_account.login_not_online", ModlPanelCommand.loginFailureKey(409, "PANEL_LINK_NOT_ONLINE"));
        assertEquals("panel_account.rate_limited", ModlPanelCommand.loginFailureKey(429, "RATE_LIMITED"));
        assertNull(ModlPanelCommand.loginFailureKey(404, "NOT_FOUND"));
        assertNull(ModlPanelCommand.loginFailureKey(400, "INVALID_ARGUMENT"));
    }

    @Test
    void mapsLoginLinkFailuresWithoutACodeByStatus() {
        assertEquals("panel_account.login_not_linked", ModlPanelCommand.loginFailureKey(404, null));
        assertEquals("panel_account.login_not_online", ModlPanelCommand.loginFailureKey(409, null));
        assertEquals("panel_account.rate_limited", ModlPanelCommand.loginFailureKey(429, null));
        assertNull(ModlPanelCommand.loginFailureKey(500, null));
    }

    @Test
    void aSpecificRefusalUsesItsOwnMessage() {
        assertEquals("Invalid code", ModlPanelCommand.linkFailureMessage(locale,
                new CompletionException(new ApiClientException(400, "bad", "PANEL_LINK_CODE_INVALID"))).plainText());
        assertEquals("Not online", ModlPanelCommand.loginFailureMessage(locale,
                new CompletionException(new ApiClientException(409, "offline", "PANEL_LINK_NOT_ONLINE"))).plainText());
    }

    @Test
    void aMovingDatabaseUsesTheSharedMessage() {
        PanelUnavailableException moving = new PanelUnavailableException("/v1/minecraft/panel/link-account", 503, "moving",
                ApiFailures.DATABASE_MOVING);

        assertEquals("Moving", ModlPanelCommand.linkFailureMessage(locale, new CompletionException(moving)).plainText());
        assertEquals("Moving", ModlPanelCommand.loginFailureMessage(locale, new CompletionException(moving)).plainText());
    }

    @Test
    void anUnavailablePanelUsesTheSharedMessage() {
        assertEquals("Panel restarting", ModlPanelCommand.loginFailureMessage(locale,
                new CompletionException(new PanelUnavailableException("/v1/minecraft/panel/login-link", 503, "down"))).plainText());
    }

    @Test
    void anyOtherFailureUsesTheCommandsGenericMessage() {
        assertEquals("Could not link", ModlPanelCommand.linkFailureMessage(locale,
                new CompletionException(new ApiClientException(400, "bad", "INVALID_ARGUMENT"))).plainText());
        assertEquals("Could not create link", ModlPanelCommand.loginFailureMessage(locale,
                new CompletionException(new IllegalStateException("broken"))).plainText());
    }
}
