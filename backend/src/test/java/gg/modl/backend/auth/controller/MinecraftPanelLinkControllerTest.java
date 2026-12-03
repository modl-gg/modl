package gg.modl.backend.auth.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.auth.link.AccountLinkResult;
import gg.modl.backend.auth.link.LoginLinkIssue;
import gg.modl.backend.auth.link.MinecraftAccountLinkService;
import gg.modl.backend.auth.link.PanelLinkFailures;
import gg.modl.backend.auth.link.PanelLoginLinkService;
import gg.modl.backend.auth.link.PlayerLinkThrottle;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftPanelLinkControllerTest {
    private static final String UUID = "123e4567-e89b-12d3-a456-426614174000";
    private static final String LINK_BODY =
        "{\"minecraftUuid\":\"" + UUID + "\",\"minecraftUsername\":\"byteful\",\"code\":\"ABCD-1234\"}";
    private static final String LOGIN_BODY = "{\"minecraftUuid\":\"" + UUID + "\"}";

    private MinecraftAccountLinkService accountLinks;
    private PanelLoginLinkService loginLinks;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        accountLinks = mock(MinecraftAccountLinkService.class);
        loginLinks = mock(PanelLoginLinkService.class);
        server = TestServers.server("Demo", "admin@example.com");
        mockMvc = MockMvcBuilders
            .standaloneSetup(new MinecraftPanelLinkController(accountLinks, loginLinks, mock(PlayerLinkThrottle.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .defaultRequest(post("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void anInvalidLinkCodeAnswersWithItsCode() throws Exception {
        redeemAnswers(AccountLinkResult.INVALID_CODE);

        expectError(link(), 400, PanelLinkFailures.CODE_INVALID);
    }

    @Test
    void anAlreadyLinkedAccountAnswersWithItsCode() throws Exception {
        redeemAnswers(AccountLinkResult.ALREADY_LINKED);

        expectError(link(), 409, PanelLinkFailures.ALREADY_LINKED);
    }

    @Test
    void aLinkedAccountStillAnswersLinked() throws Exception {
        redeemAnswers(AccountLinkResult.LINKED);

        link().andExpect(status().isOk()).andExpect(jsonPath("$.linked").value(true));
    }

    @Test
    void anUnlinkedPlayerAnswersWithItsCode() throws Exception {
        when(loginLinks.issue(server, UUID)).thenReturn(new LoginLinkIssue.NotLinked());

        expectError(loginLink(), 404, PanelLinkFailures.NOT_LINKED);
    }

    @Test
    void anOfflinePlayerAnswersWithItsCode() throws Exception {
        when(loginLinks.issue(server, UUID)).thenReturn(new LoginLinkIssue.NotOnline());

        expectError(loginLink(), 409, PanelLinkFailures.NOT_ONLINE);
    }

    @Test
    void aMalformedRequestIsAGenericInvalidArgument() throws Exception {
        expectError(mockMvc.perform(post(RESTMappingV1.MINECRAFT_PANEL + "/link-account")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{")),
            400, "INVALID_ARGUMENT");
    }

    private void redeemAnswers(AccountLinkResult result) {
        when(accountLinks.redeem(eq(server), anyString(), eq(UUID), eq("byteful"))).thenReturn(result);
    }

    private ResultActions link() throws Exception {
        return mockMvc.perform(post(RESTMappingV1.MINECRAFT_PANEL + "/link-account")
            .contentType(MediaType.APPLICATION_JSON)
            .content(LINK_BODY));
    }

    private ResultActions loginLink() throws Exception {
        return mockMvc.perform(post(RESTMappingV1.MINECRAFT_PANEL + "/login-link")
            .contentType(MediaType.APPLICATION_JSON)
            .content(LOGIN_BODY));
    }

    private static void expectError(ResultActions result, int httpStatus, String code) throws Exception {
        result.andExpect(status().is(httpStatus))
            .andExpect(jsonPath("$.status").value(httpStatus))
            .andExpect(jsonPath("$.message").isNotEmpty())
            .andExpect(jsonPath("$.code").value(code));
    }
}
