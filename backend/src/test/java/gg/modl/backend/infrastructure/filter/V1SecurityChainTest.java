package gg.modl.backend.infrastructure.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import gg.modl.backend.auth.AuthConfiguration;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.auth.signin.SecondFactorDecision;
import gg.modl.backend.auth.signin.SecondFactorPolicy;
import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException.Reason;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.infrastructure.authorization.PanelAccessPolicyResolver;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.overload.AccountSlotFilter;
import gg.modl.backend.infrastructure.overload.MemoryBudget;
import gg.modl.backend.infrastructure.overload.PluginNetworks;
import gg.modl.backend.infrastructure.overload.Refusals;
import gg.modl.backend.infrastructure.overload.RequestAdmissionFilter;
import gg.modl.backend.infrastructure.overload.RequestBodyFilter;
import gg.modl.backend.infrastructure.overload.RequestLanes;
import gg.modl.backend.infrastructure.overload.RequestSlots;
import gg.modl.backend.infrastructure.proto.ProtoMessageConverterConfig;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.ratelimit.AccountRateLimitFilter;
import gg.modl.backend.infrastructure.ratelimit.FrozenTimeBuckets;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig.RateLimitTier;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig;
import gg.modl.backend.infrastructure.ratelimit.RateLimitGate;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.util.CookieUtil;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import gg.modl.backend.infrastructure.web.SameOriginPolicy;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.MinecraftCredentialVerifier;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageOrigins;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.ApiError;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class V1SecurityChainTest {
    private static final Server SERVER = TestServers.server("Alpha", "owner@example.com");
    private static final String SESSION_ID = "session-id";
    private static final String SESSION_KEY = "session-key";
    private static final String SECOND_OWNER_SESSION_ID = "second-owner-session-id";
    private static final String SECOND_OWNER_SESSION_KEY = "second-owner-session-key";
    private static final String STAFF_SESSION_ID = "staff-session-id";
    private static final String STAFF_SESSION_KEY = "staff-session-key";
    private static final String FAILING_SESSION_ID = "failing-session-id";
    private static final String FAILING_SESSION_KEY = "failing-session-key";
    private static final String FAILING_API_KEY = "failing-api-key";
    private static final SessionService SESSIONS = mock(SessionService.class);
    private static final MinecraftCredentialVerifier CREDENTIALS = mock(MinecraftCredentialVerifier.class);
    private static final String HEAVY_PANEL_PATH = "/v1/panel/staff/invite";
    private static final String FETCH_SITE_HEADER = "Sec-Fetch-Site";
    private static final String SAME_ORIGIN = "same-origin";
    private static final String MINECRAFT_UNAUTHENTICATED_BODY =
        "{\"success\":false,\"status\":401,\"error\":\"A valid API key is required\",\"message\":\"A valid API key is required\",\"code\":\"UNAUTHENTICATED\"}";
    private static final String UNAUTHENTICATED_BODY =
        "{\"success\":false,\"status\":401,\"error\":\"Authentication required\",\"message\":\"Authentication required\",\"code\":\"UNAUTHENTICATED\"}";

    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mockMvc;

    @BeforeAll
    static void startSecurityChain() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(ChainConfiguration.class);
        context.refresh();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(DatabaseFailureFilter.class)).apply(springSecurity()).build();
    }

    @AfterAll
    static void stopSecurityChain() {
        context.close();
    }

    @Test
    void authenticatedAuthEndpointsRejectAnonymousRequestsWithTheFrozenBody() throws Exception {
        MvcResult result = perform(get("/v1/panel/auth/me"));

        assertEquals(401, result.getResponse().getStatus());
        assertEquals(UNAUTHENTICATED_BODY, result.getResponse().getContentAsString());
        assertEquals(401, perform(get("/v1/panel/auth/webauthn/credentials")).getResponse().getStatus());
        assertEquals(401, perform(post("/v1/panel/auth/webauthn/register/options")).getResponse().getStatus());
    }

    @Test
    void authenticatedAuthEndpointsNeedTheSessionKeyNotJustTheCookie() throws Exception {
        assertEquals(401, perform(get("/v1/panel/auth/me").cookie(sessionCookie())).getResponse().getStatus());
        assertEquals(200, perform(authenticated(get("/v1/panel/auth/me"))).getResponse().getStatus());
    }

    @Test
    void explicitlyAnonymousAuthEndpointsStayReachable() throws Exception {
        assertEquals(200, perform(post("/v1/panel/auth/send-email-code")).getResponse().getStatus());
        assertEquals(200, perform(post("/v1/panel/auth/verify-email-code")).getResponse().getStatus());
        assertEquals(200, perform(post("/v1/panel/auth/link")).getResponse().getStatus());
        assertEquals(200, perform(post("/v1/panel/auth/logout")).getResponse().getStatus());
        assertEquals(200, perform(post("/v1/panel/auth/webauthn/login/start")).getResponse().getStatus());
        assertEquals(200, perform(get("/v1/public/setup/status")).getResponse().getStatus());
    }

    @Test
    void encodedPanelPrefixesCannotReachPanelHandlersAnonymously() throws Exception {
        for (String path : new String[] {
            "/%761/panel/settings/api-keys/panel/reveal",
            "/v1/%70anel/settings/api-keys/panel/reveal",
            "/%76%31/%70%61%6e%65%6c/settings/api-keys/panel/reveal"
        }) {
            MvcResult anonymous = perform(get(URI.create(path)));
            assertEquals(401, anonymous.getResponse().getStatus(), path);
            assertEquals(UNAUTHENTICATED_BODY, anonymous.getResponse().getContentAsString(), path);
        }
        assertEquals(200, perform(authenticated(get(URI.create("/%761/panel/settings/api-keys/panel/reveal"))))
            .getResponse().getStatus());
    }

    @Test
    void unmatchedApiPathsAreDeniedAndOnlyReadOnlyStaticRequestsPassAnonymously() throws Exception {
        assertNotFound(perform(get("/v1/unknown")), "GET /v1/unknown");
        assertNotFound(perform(authenticated(get("/v1/unknown"))), "GET /v1/unknown");
        assertNotFound(perform(get("/v1/unknown").header("X-API-Key", "key")), "GET /v1/unknown");
        assertNotFound(perform(post("/v2/unknown")), "POST /v2/unknown");
        assertNotFound(perform(get("/v3/unknown")), "GET /v3/unknown");
        assertNotFound(perform(get("/actuator/env")), "GET /actuator/env");
        assertNotFound(perform(get("/actuator")), "GET /actuator");
        assertEquals(404, perform(get("/panel/settings")).getResponse().getStatus());
        assertEquals(401, perform(post("/panel/settings")).getResponse().getStatus());
    }

    private static void assertNotFound(MvcResult result, String request) throws Exception {
        assertEquals(404, result.getResponse().getStatus(), request);
        assertEquals("{\"success\":false,\"status\":404,\"error\":\"No endpoint found for " + request
            + "\",\"message\":\"No endpoint found for " + request + "\",\"code\":\"NOT_FOUND\"}",
            result.getResponse().getContentAsString(), request);
    }

    @Test
    void minecraftApiStillRequiresTheApiKey() throws Exception {
        assertEquals(401, perform(post("/v1/minecraft/players/lookup")).getResponse().getStatus());
        assertEquals(401, perform(post(URI.create("/%761/minecraft/players/lookup"))).getResponse().getStatus());
    }

    @Test
    void minecraftApiRejectionCarriesTheStandardErrorBody() throws Exception {
        MvcResult rejected = perform(post("/v1/minecraft/players/lookup"));

        assertEquals(401, rejected.getResponse().getStatus());
        assertEquals(MINECRAFT_UNAUTHENTICATED_BODY, rejected.getResponse().getContentAsString());
    }

    @Test
    void accountBudgetsFollowTheAuthenticatedAccountNotTheFirstSessionCookie() throws Exception {
        int capacity = RateLimitTier.PANEL_HEAVY.getCapacity();
        for (int attempt = 0; attempt < capacity; attempt++) {
            MockHttpServletRequestBuilder request = attempt % 2 == 0
                ? behindForgedCookie(attempt, SESSION_ID, SESSION_KEY)
                : behindForgedCookie(attempt, SECOND_OWNER_SESSION_ID, SECOND_OWNER_SESSION_KEY);
            assertEquals(200, perform(request).getResponse().getStatus());
        }

        MvcResult exhausted = perform(behindForgedCookie(capacity, SECOND_OWNER_SESSION_ID, SECOND_OWNER_SESSION_KEY));
        MvcResult otherStaff = perform(behindForgedCookie(capacity, STAFF_SESSION_ID, STAFF_SESSION_KEY));

        assertEquals(429, exhausted.getResponse().getStatus());
        assertNotNull(exhausted.getResponse().getHeader("Retry-After"));
        assertEquals(200, otherStaff.getResponse().getStatus());
    }

    @Test
    void responsesNeverCarryHsts() throws Exception {
        MvcResult result = perform(get("/v1/public/setup/status").secure(true));

        assertNull(result.getResponse().getHeader("Strict-Transport-Security"));
        assertEquals("DENY", result.getResponse().getHeader("X-Frame-Options"));
    }

    @Test
    void everyResponseCarriesTheContentSecurityPolicy() throws Exception {
        for (MvcResult result : new MvcResult[] {perform(get("/v1/public/setup/status")), perform(get("/panel/settings"))}) {
            String policy = result.getResponse().getHeader("Content-Security-Policy");
            assertNotNull(policy);
            assertTrue(policy.contains("script-src 'self'") && policy.contains("frame-ancestors 'none'"), policy);
        }
    }

    @Test
    void privatePagesAreKeptOutOfSearchEnginesFromTheFirstResponse() throws Exception {
        assertEquals("noindex", perform(get("/panel/settings")).getResponse().getHeader("X-Robots-Tag"));
        assertEquals("noindex", perform(get("/ticket/SUPPORT-100001?key=secret")).getResponse().getHeader("X-Robots-Tag"));
        assertNull(perform(get("/knowledgebase")).getResponse().getHeader("X-Robots-Tag"));
        assertNull(perform(get("/v1/public/setup/status")).getResponse().getHeader("X-Robots-Tag"));
    }

    @ParameterizedTest
    @MethodSource("databaseFailures")
    void aSessionLookupThatTheDatabaseRefusesIsAnsweredAsJson(RuntimeException failure, String code) throws Exception {
        doThrow(failure).when(SESSIONS).authenticateAllowingPendingSecondFactor(SERVER, FAILING_SESSION_ID, FAILING_SESSION_KEY);

        MvcResult refused = perform(withFailingSession(get("/v1/panel/auth/me")));

        assertEquals(503, refused.getResponse().getStatus());
        assertTrue(refused.getResponse().getContentAsString().contains("\"code\":\"" + code + "\""));
        assertEquals("DENY", refused.getResponse().getHeader("X-Frame-Options"));
    }

    @ParameterizedTest
    @MethodSource("databaseFailures")
    void aKeyLookupThatTheDatabaseRefusesIsAnsweredAsProtobuf(RuntimeException failure, String code) throws Exception {
        doThrow(failure).when(CREDENTIALS).verify(FAILING_API_KEY);

        MvcResult refused = perform(post("/v3/minecraft/players/login-check").header(RequestHeader.API_KEY, FAILING_API_KEY));

        assertEquals(503, refused.getResponse().getStatus());
        assertEquals(code, ApiError.parseFrom(refused.getResponse().getContentAsByteArray()).getCode());
    }

    @ParameterizedTest
    @MethodSource("databaseFailures")
    void aKeyLookupThatFailsBeforeTheSecurityChainIsAnsweredToo(RuntimeException failure, String code) throws Exception {
        doThrow(failure).when(CREDENTIALS).isValid(FAILING_API_KEY);
        RequestAdmissionFilter admission = new RequestAdmissionFilter(new RequestLanes(CREDENTIALS, new PluginNetworks()), new RequestSlots(),
            new MemoryBudget(), mock(ClientNetworkResolver.class), new Refusals(new ProtobufErrorResponseWriter()));
        MockMvc server = MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(DatabaseFailureFilter.class), admission).build();

        MvcResult refused = server.perform(post("/v3/minecraft/players/login-check").header(RequestHeader.API_KEY, FAILING_API_KEY)).andReturn();

        assertEquals(503, refused.getResponse().getStatus());
        assertEquals(code, ApiError.parseFrom(refused.getResponse().getContentAsByteArray()).getCode());
    }

    @Test
    void anyOtherFailureStillLeavesTheChain() {
        IllegalStateException failure = new IllegalStateException("not a database failure");
        doThrow(failure).when(SESSIONS).authenticateAllowingPendingSecondFactor(SERVER, FAILING_SESSION_ID, FAILING_SESSION_KEY);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> perform(withFailingSession(get("/v1/panel/auth/me")))));
    }

    private static Stream<Arguments> databaseFailures() {
        return Stream.of(
            Arguments.of(new DatabaseBusyException("busy", Duration.ofSeconds(1)), "DATABASE_BUSY"),
            Arguments.of(new DatabaseUnavailableException(Reason.MOVING), "DATABASE_MOVING"));
    }

    private static MockHttpServletRequestBuilder withFailingSession(MockHttpServletRequestBuilder builder) {
        return builder.cookie(sessionCookie(FAILING_SESSION_ID)).header(RequestHeader.SESSION_KEY, FAILING_SESSION_KEY);
    }

    private static MvcResult perform(MockHttpServletRequestBuilder builder) throws Exception {
        RequestBuilder request = builder.requestAttr(RequestAttribute.SERVER, SERVER);
        return mockMvc.perform(request).andReturn();
    }

    private static MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder builder) {
        return builder.cookie(sessionCookie()).header(RequestHeader.SESSION_KEY, SESSION_KEY);
    }

    private static Cookie sessionCookie() {
        return sessionCookie(SESSION_ID);
    }

    private static Cookie sessionCookie(String sessionId) {
        return new Cookie(new AuthConfiguration().getSessionCookieName(), sessionId);
    }

    private static MockHttpServletRequestBuilder behindForgedCookie(int attempt, String sessionId, String sessionKey) {
        return post(HEAVY_PANEL_PATH)
            .cookie(sessionCookie("forged-" + attempt), sessionCookie(sessionId))
            .header(RequestHeader.SESSION_KEY, sessionKey)
            .header(FETCH_SITE_HEADER, SAME_ORIGIN);
    }

    @Configuration
    @EnableWebMvc
    @Import({V1SecurityConfig.class, ProtoMessageConverterConfig.class})
    static class ChainConfiguration {

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler(new ProtobufErrorResponseWriter());
        }

        @Bean
        DatabaseFailureFilter databaseFailureFilter(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
            return new DatabaseFailureFilter(resolver);
        }

        @Bean
        StorageOrigins storageOrigins() {
            return Set::of;
        }

        @Bean
        AuthConfiguration authConfiguration() {
            return new AuthConfiguration();
        }

        @Bean
        SessionAuthenticationFilter sessionAuthenticationFilter(AuthConfiguration authConfiguration) {
            AuthSessionData session = new AuthSessionData(SESSION_ID, "owner@example.com", Instant.now(),
                Instant.ofEpochMilli(System.currentTimeMillis() + 60_000), AuthMethod.EMAIL_CODE, false);
            AuthSessionData secondOwnerSession = new AuthSessionData(SECOND_OWNER_SESSION_ID, "owner@example.com", Instant.now(),
                Instant.ofEpochMilli(System.currentTimeMillis() + 60_000), AuthMethod.EMAIL_CODE, false);
            when(SESSIONS.authenticateAllowingPendingSecondFactor(SERVER, SECOND_OWNER_SESSION_ID, SECOND_OWNER_SESSION_KEY))
                .thenReturn(Optional.of(secondOwnerSession));
            AuthSessionData staffSession = new AuthSessionData(STAFF_SESSION_ID, "staff@example.com", Instant.now(),
                Instant.ofEpochMilli(System.currentTimeMillis() + 60_000), AuthMethod.EMAIL_CODE, false);
            when(SESSIONS.authenticateAllowingPendingSecondFactor(SERVER, SESSION_ID, SESSION_KEY)).thenReturn(Optional.of(session));
            when(SESSIONS.authenticateAllowingPendingSecondFactor(SERVER, STAFF_SESSION_ID, STAFF_SESSION_KEY)).thenReturn(Optional.of(staffSession));
            SecondFactorPolicy admitAll = mock(SecondFactorPolicy.class);
            when(admitAll.decide(any(), any(), any())).thenReturn(SecondFactorDecision.ADMIT);
            return new SessionAuthenticationFilter(SESSIONS, new CookieUtil(authConfiguration), admitAll);
        }

        @Bean
        AccountRateLimitFilter accountRateLimitFilter() {
            return new AccountRateLimitFilter(new RateLimitGate(new RateLimitConfig(FrozenTimeBuckets.pool()), new ClientIpResolver(),
                new ProtobufErrorResponseWriter(), CREDENTIALS));
        }

        @Bean
        AccountSlotFilter accountSlotFilter() {
            return new AccountSlotFilter(new RequestSlots(), new Refusals(new ProtobufErrorResponseWriter()));
        }

        @Bean
        RequestBodyFilter requestBodyFilter() {
            return new RequestBodyFilter(new MemoryBudget(), new Refusals(new ProtobufErrorResponseWriter()));
        }

        @Bean
        ApiKeyFilter apiKeyFilter() {
            return new ApiKeyFilter(CREDENTIALS, mock(InstanceContext.class), new ProtobufErrorResponseWriter(),
                new RateLimitGate(new RateLimitConfig(FrozenTimeBuckets.pool()), new ClientIpResolver(), new ProtobufErrorResponseWriter(), CREDENTIALS));
        }

        @Bean
        PanelPermissionFilter panelPermissionFilter() {
            PermissionService permissionService = mock(PermissionService.class);
            when(permissionService.isSuperAdmin(any(Server.class), anyString())).thenReturn(true);
            return new PanelPermissionFilter(permissionService, mock(RoleAuthorization.class), mock(PanelAccessPolicyResolver.class));
        }

        @Bean
        OriginCsrfFilter originCsrfFilter(AuthConfiguration authConfiguration) {
            return new OriginCsrfFilter(authConfiguration, new SameOriginPolicy(mock(PublicUrls.class)));
        }

        @Bean
        StubEndpoints stubEndpoints() {
            return new StubEndpoints();
        }
    }

    @RestController
    static class StubEndpoints {

        @GetMapping("/v1/panel/auth/me")
        String me() {
            return "me";
        }

        @GetMapping("/v1/panel/auth/webauthn/credentials")
        String credentials() {
            return "credentials";
        }

        @PostMapping("/v1/panel/auth/webauthn/register/options")
        String registerOptions() {
            return "register";
        }

        @PostMapping({
            "/v1/panel/auth/send-email-code",
            "/v1/panel/auth/verify-email-code",
            "/v1/panel/auth/link",
            "/v1/panel/auth/logout",
            "/v1/panel/auth/webauthn/login/start"
        })
        String anonymousAuth() {
            return "anonymous";
        }

        @PostMapping(HEAVY_PANEL_PATH)
        String invite() {
            return "invited";
        }

        @GetMapping("/v1/panel/settings/api-keys/panel/reveal")
        String reveal() {
            return "secret";
        }

        @GetMapping({"/v1/public/setup/status", "/v1/unknown"})
        String publicEndpoint() {
            return "public";
        }

        @PostMapping("/v1/minecraft/players/lookup")
        String minecraftLookup() {
            return "lookup";
        }
    }
}
