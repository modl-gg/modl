package gg.modl.backend.punishment.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PunishmentTypesResponse;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;

class MinecraftPunishmentTypeV3ControllerTest {
    private PunishmentTypeService punishmentTypeService;
    private PunishmentDefaultSettingsService punishmentDefaults;
    private MockMvc v3MockMvc;
    private MockMvc v1MockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        punishmentTypeService = mock(PunishmentTypeService.class);
        punishmentDefaults = TestPunishmentDefaults.unsaved();
        server = TestServers.server("Demo", "admin@example.com");

        v3MockMvc = MockMvcBuilders.standaloneSetup(new MinecraftPunishmentTypeV3Controller(punishmentTypeService, punishmentDefaults))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter())
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();

        v1MockMvc = MockMvcBuilders.standaloneSetup(new MinecraftPunishmentTypeController(punishmentTypeService))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void v3PunishmentTypesReturnsBinaryResponseMappedFromService() throws Exception {
        PunishmentType punishmentType = PunishmentType.builder()
            .id(12)
            .ordinal(7)
            .name("Chat Abuse")
            .category("Social")
            .staffDescription("Staff text")
            .playerDescription("Player text")
            .customizable(true)
            .durations(new PunishmentDurations(
                offenseDurations(new DurationDetail(30, "minutes", "mute")),
                offenseDurations(new DurationDetail(2, "hours", "mute")),
                offenseDurations(new DurationDetail(1, "days", "mute"))
            ))
            .points(new PunishmentPoints(1, 2, 3))
            .customPoints(5)
            .canBeAltBlocking(true)
            .canBeStatWiping(false)
            .singleSeverityPunishment(true)
            .permanentUntilSkinChange(false)
            .permanentUntilUsernameChange(true)
            .build();
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(punishmentType));

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/punishments/types")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        PunishmentTypesResponse response = PunishmentTypesResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertEquals(1, response.getDataCount());
        PunishmentTypesResponse.PunishmentTypeData type = response.getData(0);
        assertEquals("Chat Abuse", type.getName());
        assertEquals("Social", type.getCategory());
        assertEquals("Staff text", type.getStaffDescription());
        assertEquals("Player text", type.getPlayerDescription());
        assertEquals(12, type.getId());
        assertEquals(7, type.getOrdinal());
        assertTrue(type.getIsCustomizable());
        assertEquals(5, type.getCustomPoints());
        assertTrue(type.getCanBeAltBlocking());
        assertFalse(type.getCanBeStatWiping());
        assertTrue(type.getSingleSeverityPunishment());
        assertFalse(type.getPermanentUntilSkinChange());
        assertTrue(type.getPermanentUntilUsernameChange());
        assertEquals(2, type.getPoints().getFieldsOrThrow("regular").getNumberValue());
        assertEquals("hours", firstOffenseUnit(type, "regular"));
        verify(punishmentTypeService).getPunishmentTypes(same(server));
    }

    @Test
    void v3PunishmentTypesCarryOnlyTheDurationsInEffect() throws Exception {
        DurationDetail hour = new DurationDetail(1, "hours", "mute");
        DurationDetail week = new DurationDetail(7, "days", "mute");
        PunishmentType perSeverity = muteType("Spam", 8, null).toBuilder()
            .singleSeverityPunishment(false).singleSeverityDurations(offenseDurations(week)).build();
        PunishmentType singleSeverity = muteType("Chat Abuse", 7, null).toBuilder()
            .singleSeverityPunishment(true).singleSeverityDurations(new OffenseLevelDurations(hour, week, week)).build();
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(perSeverity, singleSeverity));

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/punishments/types")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andReturn();

        PunishmentTypesResponse response = PunishmentTypesResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(Set.of("low", "regular", "severe"), response.getData(0).getDurations().getFieldsMap().keySet());
        assertEquals("minutes", firstOffenseUnit(response.getData(0), "low"));
        assertEquals(Set.of("regular"), response.getData(1).getDurations().getFieldsMap().keySet());
        assertEquals("hours", firstOffenseUnit(response.getData(1), "regular"));
        assertEquals(1, response.getData(1).getDurations().getFieldsOrThrow("regular").getStructValue()
            .getFieldsOrThrow("first").getStructValue().getFieldsOrThrow("value").getNumberValue());
    }

    @Test
    void v3PunishmentTypesCarryTheVoiceToggleDefaultOnlyForMutesThatOfferTheToggle() throws Exception {
        PunishmentType chatAndVoice = muteType("Chat Abuse", 7, null);
        PunishmentType chatOnly = muteType("Spam", 8, VoiceScope.CHAT);
        PunishmentType voiceOnly = muteType("Voice Abuse", 9, VoiceScope.VOICE);
        PunishmentType ban = PunishmentType.builder().id(10).ordinal(10).name("Cheating").category("Gameplay")
            .customizable(true).voiceScope(VoiceScope.CHAT)
            .durations(new PunishmentDurations(
                offenseDurations(new DurationDetail(1, "days", "ban")),
                offenseDurations(new DurationDetail(1, "days", "ban")),
                offenseDurations(new DurationDetail(1, "days", "ban"))))
            .build();
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(chatAndVoice, chatOnly, voiceOnly, ban));

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/punishments/types")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andReturn();

        PunishmentTypesResponse response = PunishmentTypesResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertTrue(response.getData(0).hasVoiceToggleDefault());
        assertTrue(response.getData(0).getVoiceToggleDefault());
        assertTrue(response.getData(1).hasVoiceToggleDefault());
        assertFalse(response.getData(1).getVoiceToggleDefault());
        assertFalse(response.getData(2).hasVoiceToggleDefault());
        assertFalse(response.getData(3).hasVoiceToggleDefault());
    }

    @Test
    void v3PunishmentTypesStartTheSilentToggleAtTheNetworkOrTheTypeSetting() throws Exception {
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(
            muteType("Spam", 8, null), muteType("Chat Abuse", 7, null).toBuilder().silentByDefault(true).build()));

        for (boolean networkSilent : new boolean[] {true, false}) {
            when(punishmentDefaults.silentByDefault()).thenReturn(networkSilent);

            MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/punishments/types")
                    .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
                .andExpect(status().isOk())
                .andReturn();

            PunishmentTypesResponse response = PunishmentTypesResponse.parseFrom(result.getResponse().getContentAsByteArray());
            assertEquals(networkSilent, response.getData(0).getSilentToggleDefault());
            assertTrue(response.getData(1).getSilentToggleDefault());
        }
    }

    @Test
    void v1PunishmentTypesStillReturnsJsonResponse() throws Exception {
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(PunishmentType.builder()
            .id(1)
            .ordinal(0)
            .name("Kick")
            .category("Administrative")
            .build()));

        MvcResult result = v1MockMvc.perform(get(RESTMappingV1.MINECRAFT_PUNISHMENTS + "/types")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsString());
        assertEquals(200, json.get("status").asInt());
        assertEquals("Kick", json.get("data").get(0).get("name").asString());
    }

    private static String firstOffenseUnit(PunishmentTypesResponse.PunishmentTypeData type, String severity) {
        return type.getDurations()
            .getFieldsOrThrow(severity)
            .getStructValue()
            .getFieldsOrThrow("first")
            .getStructValue()
            .getFieldsOrThrow("unit")
            .getStringValue();
    }

    private static PunishmentType muteType(String name, int ordinal, @Nullable VoiceScope scope) {
        return PunishmentType.builder().id(ordinal).ordinal(ordinal).name(name).category("Social").customizable(true)
            .voiceScope(scope)
            .durations(new PunishmentDurations(
                offenseDurations(new DurationDetail(30, "minutes", "mute")),
                offenseDurations(new DurationDetail(2, "hours", "mute")),
                offenseDurations(new DurationDetail(1, "days", "mute"))))
            .build();
    }

    private static OffenseLevelDurations offenseDurations(DurationDetail detail) {
        return new OffenseLevelDurations(detail, detail, detail);
    }
}
