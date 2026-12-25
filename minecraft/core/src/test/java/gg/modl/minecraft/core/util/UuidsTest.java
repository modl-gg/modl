package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UuidsTest {
    @Test
    void aWellFormedIdIsParsed() {
        UUID uuid = UUID.randomUUID();

        assertEquals(uuid, Uuids.parse(uuid.toString()));
    }

    @Test
    void aMissingEmptyOrMalformedIdIsNoId() {
        assertNull(Uuids.parse(null));
        assertNull(Uuids.parse(""));
        assertNull(Uuids.parse("not-a-uuid"));
    }
}
