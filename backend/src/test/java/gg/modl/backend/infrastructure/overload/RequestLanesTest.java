package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.instance.MinecraftCredentialVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RequestLanesTest {
    private static final String KEY = "plugin-key";
    private static final String UPLOAD = "/v1/storage/objects/replays/one.replay";

    private final MinecraftCredentialVerifier credentials = mock(MinecraftCredentialVerifier.class);
    private final RequestLanes lanes = new RequestLanes(credentials, new PluginNetworks());

    @BeforeEach
    void acceptTheKey() {
        when(credentials.isValid(KEY)).thenReturn(true);
    }

    @Test
    void strangersCannotReachTheLanesOfOthers() {
        assertThat(laneOf("POST", RESTMappingV3.MINECRAFT_LOGIN_CHECK, "")).isEqualTo(RequestLane.PUBLIC);
        assertThat(laneOf("POST", RESTMappingV3.MINECRAFT_LOGIN_CHECK, KEY)).isEqualTo(RequestLane.LOGIN);
        assertThat(laneOf("POST", "/v1/panel/auth/login", "")).isEqualTo(RequestLane.SIGN_IN);
        assertThat(laneOf("POST", "/v1/realtime/ws", "")).isEqualTo(RequestLane.PUBLIC);
        assertThat(laneOf("POST", "/index.html", "")).isEqualTo(RequestLane.PUBLIC);
    }

    @Test
    void sharedFilesDoNotHoldTheLaneOfTickets() {
        assertThat(laneOf("GET", "/v1/public/replays/shared/token/file", "")).isEqualTo(RequestLane.TRANSFER);
        assertThat(laneOf("GET", "/v1/public/tickets/one", "")).isEqualTo(RequestLane.PUBLIC);
    }

    @Test
    void uploadsFromAKnownGameServerDoNotShareTheLaneOfVisitors() {
        assertThat(laneOf("PUT", UPLOAD, "")).isEqualTo(RequestLane.TRANSFER);

        laneOf("POST", RESTMappingV3.MINECRAFT_LOGIN_CHECK, KEY);

        assertThat(laneOf("PUT", UPLOAD, "")).isEqualTo(RequestLane.PLUGIN_UPLOAD);
    }

    private RequestLane laneOf(String method, String path, String key) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader(RequestHeader.API_KEY, key);
        return lanes.laneOf(request, RouteGroups.classify(request));
    }
}
