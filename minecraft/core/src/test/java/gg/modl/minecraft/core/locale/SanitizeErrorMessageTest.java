package gg.modl.minecraft.core.locale;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SanitizeErrorMessageTest {
    private final LocaleManager locale = new LocaleManager();

    @Test
    void aMessageNamingAPlayerThatContainsNullIsShown() {
        assertShownAsIs("Player nullbyte has no active punishment");
    }

    @Test
    void aMessageWithADomainIsShown() {
        assertShownAsIs("See panel.example.com for details");
    }

    @Test
    void aLocaleKeyIsHidden() {
        assertUnknownError("messages.unknown_error");
    }

    @Test
    void aJavaExceptionIsHidden() {
        assertUnknownError("Request failed: java.net.SocketTimeoutException");
    }

    @Test
    void anExceptionPrefixIsRemoved() {
        assertEquals("Ticket is locked", locale.sanitizeErrorMessage("java.lang.IllegalStateException: Ticket is locked").legacyText());
    }

    @Test
    void aNullPointerDescriptionIsHidden() {
        assertUnknownError("Cannot invoke \"String.length()\" because \"s\" is null");
    }

    @Test
    void playerNotFoundIsLocalized() {
        assertEquals(locale.text("general.player_not_found").legacyText(), locale.sanitizeErrorMessage("Player not found").legacyText());
    }

    private void assertShownAsIs(String message) {
        assertEquals(message, locale.sanitizeErrorMessage(message).legacyText());
    }

    private void assertUnknownError(String message) {
        assertEquals(locale.text("messages.unknown_error").legacyText(), locale.sanitizeErrorMessage(message).legacyText());
    }
}
