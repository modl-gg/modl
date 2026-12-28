package gg.modl.backend.minecraft;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.protobuf.ByteString;
import com.google.protobuf.UnknownFieldSet;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.player.controller.MinecraftSyncV3Controller;
import gg.modl.backend.player.service.MinecraftSyncService;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.SyncDataView;
import gg.modl.backend.player.service.SyncProtoFactory;
import gg.modl.backend.player.dto.response.SyncInForceView;
import gg.modl.backend.player.dto.response.SyncPunishmentEntry;
import gg.modl.backend.player.dto.response.SyncResult;
import gg.modl.backend.server.connection.ConnectedServerRegistry;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.SyncOnlinePlayer;
import gg.modl.proto.modl.v1.SyncRequest;
import gg.modl.proto.modl.v1.SyncResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftSyncV3ControllerTest {
    private static final int REMOVED_CHAT_LOGS_FIELD = 4;

    private MinecraftSyncService minecraftSyncService;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        minecraftSyncService = mock(MinecraftSyncService.class);
        server = TestServers.server("Demo", "admin@example.com");

        mockMvc = MockMvcBuilders.standaloneSetup(new MinecraftSyncV3Controller(minecraftSyncService, new SyncProtoFactory(),
            mock(ConnectedServerRegistry.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter())
            .defaultRequest(post("/")
                .requestAttr(RequestAttribute.SERVER, server)
                .requestAttr(RequestAttribute.MINECRAFT_CREDENTIAL, MinecraftCredential.instanceKey()))
            .build();
    }

    @Test
    void v3SyncAcceptsBinaryRequestAndReturnsBinaryResponse() throws Exception {
        when(minecraftSyncService.sync(
            same(server),
            eq("2026-05-12T00:00:00Z"),
            any(),
            eq("hub")
        )).thenReturn(new SyncResult(
            "2026-05-12T00:00:01Z",
            new SyncDataView(
                List.of(new SyncPunishmentEntry(
                    "11111111-2222-3333-4444-555555555555",
                    "Byteful",
                    new SimplePunishmentView(
                        "punishment-1",
                        "Ban",
                        null,
                        0,
                        2,
                        true,
                        null,
                        "Rule violation",
                        null,
                        0L,
                        null,
                        List.of(),
                        false, MuteChannels.NONE, false
                    ))),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                1_700_000_000_000L,
                1_700_000_001_000L,
                List.of(),
                "https://panel.example.com",
                List.of(new SyncInForceView("11111111-2222-3333-4444-555555555555", "Byteful", null, List.of()))
            )
        ));

        SyncRequest request = SyncRequest.newBuilder()
            .setLastSyncTimestamp("2026-05-12T00:00:00Z")
            .setServerName("hub")
            .addOnlinePlayers(SyncOnlinePlayer.newBuilder()
                .setUuid("11111111-2222-3333-4444-555555555555")
                .setUsername("Byteful")
                .setIpAddress("198.51.100.15")
                .build())
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/players/sync")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        SyncResponse response = SyncResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals("2026-05-12T00:00:01Z", response.getTimestamp());
        assertEquals("11111111-2222-3333-4444-555555555555", response.getData().getPendingPunishments(0).getMinecraftUuid());
        assertEquals("Ban", response.getData().getPendingPunishments(0).getPunishment().getType());
        assertEquals(1_700_000_000_000L, response.getData().getStaffPermissionsUpdatedAt());
        assertEquals(1_700_000_001_000L, response.getData().getPunishmentTypesUpdatedAt());
        assertEquals("https://panel.example.com", response.getData().getPanelUrl());
        assertEquals("11111111-2222-3333-4444-555555555555", response.getData().getInForce(0).getMinecraftUuid());
        assertEquals(0, response.getData().getInForce(0).getMutesCount());

        verify(minecraftSyncService).sync(
            same(server),
            eq("2026-05-12T00:00:00Z"),
            any(),
            eq("hub")
        );
    }

    @Test
    void v3SyncIgnoresLogsAnOlderPluginStillSends() throws Exception {
        when(minecraftSyncService.sync(same(server), any(), any(), eq("hub"))).thenReturn(new SyncResult(
            "2026-05-12T00:00:01Z",
            new SyncDataView(List.of(), List.of(), List.of(), List.of(), List.of(), null, null, null,
                "https://panel.example.com", List.of())));
        SyncRequest request = SyncRequest.newBuilder()
            .setServerName("hub")
            .setUnknownFields(UnknownFieldSet.newBuilder()
                .addField(REMOVED_CHAT_LOGS_FIELD, UnknownFieldSet.Field.newBuilder()
                    .addLengthDelimited(ByteString.copyFromUtf8("a chat line"))
                    .build())
                .build())
            .build();

        mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/players/sync")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk());

        verify(minecraftSyncService).sync(same(server), any(), any(), eq("hub"));
    }
}
