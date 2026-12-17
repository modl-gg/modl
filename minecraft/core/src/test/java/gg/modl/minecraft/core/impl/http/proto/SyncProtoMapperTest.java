package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.proto.modl.v1.SimplePunishment;
import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncInForce;
import gg.modl.proto.modl.v1.SyncResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncProtoMapperTest {
    @Test
    void theInForceSnapshotKeepsAMissingMuteMissing() {
        SyncResponse response = SyncResponse.newBuilder().setData(SyncData.newBuilder().addInForce(SyncInForce.newBuilder()
                .setMinecraftUuid("11111111-2222-3333-4444-555555555555")
                .setUsername("Byteful")
                .setBan(SimplePunishment.newBuilder().setId("BAN00001").setCategory("BAN"))))
            .build();

        gg.modl.minecraft.api.http.response.SyncResponse.InForce inForce =
            SyncProtoMapper.toSyncResponse(response).getData().getInForce().get(0);

        assertEquals("11111111-2222-3333-4444-555555555555", inForce.getMinecraftUuid());
        assertEquals("BAN00001", inForce.getBan().getId());
        assertNull(inForce.getMute());
    }

    @Test
    void aSyncFromABackendWithoutTheSnapshotCarriesNone() {
        SyncResponse older = SyncResponse.newBuilder().setData(SyncData.getDefaultInstance()).build();

        assertTrue(SyncProtoMapper.toSyncResponse(older).getData().getInForce().isEmpty());
    }
}
