package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.ratelimit.FrozenTimeBuckets;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig.RateLimitTier;
import gg.modl.backend.infrastructure.ratelimit.RateLimitGate;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.MinecraftCredentialVerifier;
import gg.modl.backend.serverkey.service.ServerKeyCache;
import gg.modl.backend.serverkey.service.ServerKeyLastSeen;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.type.MinecraftPunishmentTypeV3Controller;
import gg.modl.backend.punishment.type.PunishmentDefaultSettingsService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.PunishmentTypesResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftV3ApiKeyFilterIntegrationTest {
    private static final String TYPES_ROUTE = RESTMappingV3.PREFIX_MINECRAFT + "/punishments/types";
    private static final String VALID_API_KEY = "valid-api-key";
    private static final String INVALID_API_KEY = "invalid-api-key";
    private static final String GUESSED_SERVER_KEY = "msk_" + "a".repeat(43);

    private InstanceContext instanceContext;
    private PunishmentTypeService punishmentTypes;
    private MockMvc mockMvc;
    private Server server;
    private ServerKeyCache serverKeys;

    @BeforeEach
    void setUp() {
        instanceContext = mock(InstanceContext.class);
        punishmentTypes = mock(PunishmentTypeService.class);
        server = TestServers.server("Demo", "admin@example.com");
        server.setApiKey(VALID_API_KEY);
        when(instanceContext.instance()).thenReturn(server);

        serverKeys = mock(ServerKeyCache.class);
        MinecraftCredentialVerifier verifier = new MinecraftCredentialVerifier(
            instanceContext, new InstanceProperties(null, null, null, null, null, null), serverKeys,
            mock(ServerKeyLastSeen.class));
        RateLimitGate gate = new RateLimitGate(new RateLimitConfig(FrozenTimeBuckets.pool()), new ClientIpResolver(),
            new ProtobufErrorResponseWriter(), verifier);
        ApiKeyFilter apiKeyFilter = new ApiKeyFilter(verifier, instanceContext, new ProtobufErrorResponseWriter(), gate);
        mockMvc = MockMvcBuilders.standaloneSetup(new MinecraftPunishmentTypeV3Controller(punishmentTypes,
                mock(PunishmentDefaultSettingsService.class)))
            .addFilters(apiKeyFilter)
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter())
            .build();
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void v3MinecraftRouteWithoutApiKeyReturnsBinaryUnauthorized() throws Exception {
        MvcResult result = mockMvc.perform(get(TYPES_ROUTE)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(401, error.getStatusCode());
        assertEquals("UNAUTHENTICATED", error.getCode());
        verifyNoInteractions(punishmentTypes);
    }

    @Test
    void v3MinecraftRouteWithInvalidApiKeyReturnsBinaryUnauthorized() throws Exception {
        MvcResult result = mockMvc.perform(get(TYPES_ROUTE)
                .header(RequestHeader.API_KEY, INVALID_API_KEY)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(401, error.getStatusCode());
        assertEquals("UNAUTHENTICATED", error.getCode());
        verifyNoInteractions(punishmentTypes);
    }

    @Test
    void anAddressThatKeepsFailingIsRefusedBeforeAnyKeyLookup() throws Exception {
        int allowedFailures = RateLimitTier.MINECRAFT_FAILED_CREDENTIAL.getCapacity();
        for (int attempt = 0; attempt < allowedFailures; attempt++) {
            mockMvc.perform(typesWithKey(GUESSED_SERVER_KEY)).andExpect(status().isUnauthorized());
        }

        mockMvc.perform(typesWithKey(GUESSED_SERVER_KEY))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        verify(serverKeys, times(allowedFailures)).findByHash(anyString());
        verifyNoInteractions(punishmentTypes);
    }

    @Test
    void validKeysAreNeverChargedAgainstTheFailureBudget() throws Exception {
        when(punishmentTypes.getPunishmentTypes(server)).thenReturn(List.of());
        for (int attempt = 0; attempt <= RateLimitTier.MINECRAFT_FAILED_CREDENTIAL.getCapacity(); attempt++) {
            mockMvc.perform(typesWithKey(VALID_API_KEY)).andExpect(status().isOk());
        }

        mockMvc.perform(typesWithKey(INVALID_API_KEY)).andExpect(status().isUnauthorized());
    }

    @Test
    void v3MinecraftRouteWithValidApiKeyUsesAuthenticatedServer() throws Exception {
        when(punishmentTypes.getPunishmentTypes(server)).thenReturn(List.of());

        MvcResult result = mockMvc.perform(get(TYPES_ROUTE)
                .header(RequestHeader.API_KEY, VALID_API_KEY)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        PunishmentTypesResponse response = PunishmentTypesResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        verify(punishmentTypes).getPunishmentTypes(same(server));
    }

    private static MockHttpServletRequestBuilder typesWithKey(String apiKey) {
        return get(TYPES_ROUTE)
            .header(RequestHeader.API_KEY, apiKey)
            .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF);
    }
}
