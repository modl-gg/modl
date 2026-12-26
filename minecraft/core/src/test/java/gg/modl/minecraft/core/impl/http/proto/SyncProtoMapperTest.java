package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.proto.modl.v1.SimplePunishment;
import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncInForce;
import gg.modl.proto.modl.v1.SyncModifiedPunishment;
import gg.modl.proto.modl.v1.SyncPunishmentOutcome;
import gg.modl.proto.modl.v1.SyncPunishmentWithModifications;
import gg.modl.proto.modl.v1.SyncResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncProtoMapperTest {
    @Test
    void theInForceSnapshotOfAPlayerWithoutAMuteListsNone() {
        SyncResponse response = SyncResponse.newBuilder().setData(SyncData.newBuilder().addInForce(SyncInForce.newBuilder()
                .setMinecraftUuid("11111111-2222-3333-4444-555555555555")
                .setUsername("Byteful")
                .setBan(SimplePunishment.newBuilder().setId("BAN00001").setCategory("BAN"))))
            .build();

        gg.modl.minecraft.api.http.response.SyncResponse.InForce inForce =
            SyncProtoMapper.toSyncResponse(response).getData().getInForce().get(0);

        assertEquals("11111111-2222-3333-4444-555555555555", inForce.getMinecraftUuid());
        assertEquals("BAN00001", inForce.getBan().getId());
        assertTrue(inForce.getMutes().isEmpty());
    }

    @Test
    void aSyncFromABackendWithoutTheSnapshotCarriesNone() {
        SyncResponse older = SyncResponse.newBuilder().setData(SyncData.getDefaultInstance()).build();

        assertTrue(SyncProtoMapper.toSyncResponse(older).getData().getInForce().isEmpty());
    }

    @Test
    void aModifiedPunishmentCarriesTheOutcomeOfThePanel() {
        assertEquals(new gg.modl.minecraft.api.http.response.SyncResponse.PunishmentOutcome(false, 9_000L),
            outcomeOf(SyncPunishmentWithModifications.newBuilder()
                .setOutcome(SyncPunishmentOutcome.newBuilder().setExpiration(9_000L))));
        assertEquals(new gg.modl.minecraft.api.http.response.SyncResponse.PunishmentOutcome(true, null),
            outcomeOf(SyncPunishmentWithModifications.newBuilder()
                .setOutcome(SyncPunishmentOutcome.newBuilder().setEnded(true))));
        assertNull(outcomeOf(SyncPunishmentWithModifications.newBuilder()));
    }

    private static gg.modl.minecraft.api.http.response.SyncResponse.PunishmentOutcome outcomeOf(
            SyncPunishmentWithModifications.Builder punishment) {
        SyncResponse response = SyncResponse.newBuilder().setData(SyncData.newBuilder()
            .addRecentlyModifiedPunishments(SyncModifiedPunishment.newBuilder()
                .setMinecraftUuid("11111111-2222-3333-4444-555555555555")
                .setPunishment(punishment.setId("MUTE0001"))))
            .build();
        return SyncProtoMapper.toSyncResponse(response).getData().getRecentlyModifiedPunishments().get(0)
            .getPunishment().getOutcome();
    }
}
