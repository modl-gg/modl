package gg.modl.backend.infrastructure.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CanonicalAliasIndexTest {
    private enum Shade {
        LIGHT,
        DARK
    }

    private static final CanonicalAliasIndex<Shade> INDEX = CanonicalAliasIndex
        .of("shade", Shade.values(), shade -> shade.name().toLowerCase(Locale.ROOT))
        .alias(Shade.DARK, "night_mode");

    @Test
    void findResolvesIdsAndAliasesAfterNormalizing() {
        assertEquals(Optional.of(Shade.LIGHT), INDEX.find(" Light "));
        assertEquals(Optional.of(Shade.DARK), INDEX.find("night-mode"));
        assertEquals(Optional.of(Shade.DARK), INDEX.find("Night Mode"));
    }

    @Test
    void findIsEmptyForUnknownBlankAndMissingValues() {
        assertTrue(INDEX.find("dim").isEmpty());
        assertTrue(INDEX.find("  ").isEmpty());
        assertTrue(INDEX.find(null).isEmpty());
    }

    @Test
    void requireThrowsAnIllegalStateWithoutTheRawValue() {
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> INDEX.require("secret-value"));

        assertFalse(failure.getMessage().contains("secret-value"));
    }

    @Test
    void requireRequestedThrowsAnInvalidArgumentWithoutTheRawValue() {
        ValidationException failure = assertThrows(ValidationException.class, () -> INDEX.requireRequested("<b>dim</b>"));

        assertEquals("INVALID_ARGUMENT", failure.getMachineCode());
        assertEquals("Unknown shade", failure.userMessage());
        assertFalse(failure.getMessage().contains("dim"));
    }

    @Test
    void requireRequestedReturnsKnownValues() {
        assertEquals(Shade.DARK, INDEX.requireRequested("night_mode"));
    }
}
