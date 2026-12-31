package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.chat.ChatCommandLogService;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.sync.MuteChannelChange;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.sync.SyncServiceContext;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.PermissionInvalidatedEvent;
import gg.modl.proto.modl.v1.PlayerNotificationPushEvent;
import gg.modl.proto.modl.v1.PunishmentPushEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.SyncAppealCode;
import gg.modl.proto.modl.v1.SyncMuteChannels;
import gg.modl.proto.modl.v1.SyncRequestedEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SyncPushHandlerTest {
    private final RecordingSync sync = new RecordingSync();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final SyncPushHandler handler = new SyncPushHandler(sync, logger, true);

    @Test
    void aSyncRequestRunsAFullSyncSoANewPanelUrlApplies() {
        handler.domainAction(RealtimeEnvelope.newBuilder()
                .setSyncRequested(SyncRequestedEvent.getDefaultInstance()).build()).run();

        assertEquals(Collections.singletonList("sync"), sync.calls);
    }

    @Test
    void aPermissionInvalidationOnlyRefreshesPermissions() {
        handler.domainAction(RealtimeEnvelope.newBuilder()
                .setPermissionInvalidated(PermissionInvalidatedEvent.getDefaultInstance()).build()).run();

        assertEquals(Collections.singletonList("permissions"), sync.calls);
    }

    @Test
    void transportPayloadsAreNotDomainEvents() {
        assertNull(handler.domainAction(RealtimeEnvelope.newBuilder().setHeartbeat(Heartbeat.getDefaultInstance()).build()));
    }

    @Test
    void aPunishmentPushWithMuteChannelsChangesThoseMutes() {
        handler.onConnected(true);
        sync.calls.clear();

        handler.receive(RealtimeEnvelope.newBuilder().setEventId("push-1")
                .setPunishmentPush(PunishmentPushEvent.newBuilder().addMuteChannels(SyncMuteChannels.newBuilder()
                        .setMinecraftUuid(UUID.randomUUID().toString()).setPunishmentId("MUTE0001")
                        .setMutesChat(true).setMutesVoice(false)))
                .build());

        assertEquals(Collections.singletonList("channels MUTE0001 chat=true voice=false"), sync.calls);
    }

    @Test
    void aPushedAppealCodeReachesItsPlayerAndNoLogLine() {
        UUID player = UUID.randomUUID();

        handler.receive(RealtimeEnvelope.newBuilder().setEventId("push-2")
                .setPlayerNotificationPush(PlayerNotificationPushEvent.newBuilder()
                        .addAppealCodes(SyncAppealCode.newBuilder().setMinecraftUuid("not a uuid")
                                .setPunishmentId("MUTE0001").setCode("W9T4RZ"))
                        .addAppealCodes(SyncAppealCode.newBuilder().setMinecraftUuid(player.toString())
                                .setPunishmentId("MUTE0001").setCode("K7M2QX")))
                .build());

        assertEquals(Collections.singletonList("code K7M2QX of MUTE0001 to " + player), sync.calls);
        assertEquals(Collections.emptyList(), logger.infos());
        assertEquals(Collections.emptyList(), logger.warnings());
        assertEquals(Collections.emptyList(), logger.debugs());
    }

    @Test
    void connectionChangesDriveTheBaselineSync() {
        handler.onConnected(true);
        handler.onConnected(false);
        handler.onDisconnected();

        assertEquals(Arrays.asList("connected", "sync", "connected", "sync", "disconnected"), sync.calls);
    }

    private static final class RecordingSync extends SyncService {
        private final List<String> calls = new ArrayList<>();

        private RecordingSync() {
            super(SyncServiceContext.builder().logger(new RecordingPluginLogger())
                    .chatCommandLogService(new ChatCommandLogService()).build());
        }

        @Override
        public void runBaselineFetch(String reason) {
            calls.add("sync");
        }

        @Override
        public void refreshStaffPermissionsNow() {
            calls.add("permissions");
        }

        @Override
        public boolean submitRealtimeApply(Runnable apply) {
            apply.run();
            return true;
        }

        @Override
        public void applyMuteChannelChange(MuteChannelChange change) {
            calls.add("channels " + change.getPunishmentId() + " chat=" + change.isChat() + " voice=" + change.isVoice());
        }

        @Override
        public void applyAppealCode(UUID player, WaitingAppealCode code) {
            calls.add("code " + code.getCode() + " of " + code.getPunishmentId() + " to " + player);
        }

        @Override
        public void setRealtimeConnected(boolean connected) {
            calls.add(connected ? "connected" : "disconnected");
        }
    }
}
