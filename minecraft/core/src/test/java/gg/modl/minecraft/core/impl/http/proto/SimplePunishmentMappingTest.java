package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.SimplePunishment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimplePunishmentMappingTest {
    @Test
    void anEmptyPunishmentHasNoCategoryAndIsNeitherABanNorAMute() {
        SimplePunishment mapped = PlayerProtoMapper.toSimplePunishment(
                gg.modl.proto.modl.v1.SimplePunishment.getDefaultInstance());

        assertNull(mapped.getCategory());
        assertFalse(mapped.isBan());
        assertFalse(mapped.isMute());
    }

    @Test
    void anUncategorizedPunishmentOnTheBanOrdinalIsNotABan() {
        SimplePunishment mapped = PlayerProtoMapper.toSimplePunishment(gg.modl.proto.modl.v1.SimplePunishment.newBuilder()
                .setOrdinal(PunishmentTypeClassifier.ORDINAL_BAN)
                .build());

        assertFalse(mapped.isBan());
    }

    @Test
    void theBackendCategoryClassifiesThePunishment() {
        SimplePunishment mapped = PlayerProtoMapper.toSimplePunishment(gg.modl.proto.modl.v1.SimplePunishment.newBuilder()
                .setCategory("MUTE")
                .build());

        assertEquals("MUTE", mapped.getCategory());
        assertTrue(mapped.isMute());
        assertFalse(mapped.isBan());
    }
}
