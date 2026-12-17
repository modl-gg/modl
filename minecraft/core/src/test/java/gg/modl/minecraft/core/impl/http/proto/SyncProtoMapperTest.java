package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncProtoMapperTest {
    @Test
    void aSyncThatListsEveryPunishmentInForceSaysSo() {
        SyncResponse complete = SyncResponse.newBuilder().setData(SyncData.newBuilder().setInForceComplete(true)).build();

        assertTrue(SyncProtoMapper.toSyncResponse(complete).getData().isInForceComplete());
    }

    @Test
    void aSyncFromABackendWithoutTheFlagIsNotTreatedAsComplete() {
        SyncResponse older = SyncResponse.newBuilder().setData(SyncData.getDefaultInstance()).build();

        assertFalse(SyncProtoMapper.toSyncResponse(older).getData().isInForceComplete());
    }
}
