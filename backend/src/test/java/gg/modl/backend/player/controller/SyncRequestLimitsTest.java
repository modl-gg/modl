package gg.modl.backend.player.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.ValidateProto;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.player.controller.MinecraftSyncV2Controller.V2SyncRequest;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.proto.modl.v1.SyncRequest;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SyncRequestLimitsTest {
    @Test
    void theWireRuleCapsOnlinePlayersAtTheSyncLimit() {
        assertThat(SyncRequest.getDescriptor().findFieldByName("online_players").getOptions()
            .getExtension(ValidateProto.field).getRepeated().getMaxItems())
            .isEqualTo(RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX);
    }

    @Test
    void theV2RequestCapsOnlinePlayersAtTheSameLimit() {
        Size size = Arrays.stream(V2SyncRequest.class.getRecordComponents())
            .filter(component -> component.getName().equals("onlinePlayers"))
            .findFirst()
            .orElseThrow()
            .getAccessor()
            .getAnnotation(Size.class);

        assertThat(size.max()).isEqualTo(RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX);
    }

    @Test
    void aV2SyncThatStillCarriesLogsIsReadWithoutThem() throws Exception {
        V2SyncRequest request = ApplicationJson.MAPPER.readValue("""
            {"lastSyncTimestamp":"2026-11-21T00:00:00Z","serverName":"lobby","serverInstanceId":"instance-1",
             "chatLogs":[{"uuid":"0f8fad5b-d9cb-469f-a165-70867728950e","username":"Steve","message":"hi",
             "timestamp":1,"server":"lobby"}],"commandLogs":[]}
            """, V2SyncRequest.class);

        assertThat(request.serverName()).isEqualTo("lobby");
        assertThat(request.serverInstanceId()).isEqualTo("instance-1");
    }
}
