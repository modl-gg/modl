package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CompatibilityHandshakeTest {
    @Test
    void theHandshakeMatchesItsFrozenFixture() {
        assertEquals(SurfaceFixtures.lines(SurfaceFixtures.COMPATIBILITY_HANDSHAKE), SurfaceFixtures.compatibilityHandshake());
    }
}
