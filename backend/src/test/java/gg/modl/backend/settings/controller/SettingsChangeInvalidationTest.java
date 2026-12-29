package gg.modl.backend.settings.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.ai.settings.PanelAiSettingsController;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.livemoderation.controller.PanelLiveModerationController;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.theme.controller.PanelPublicThemeController;
import gg.modl.proto.modl.v1.ListAiModelsRequest;
import gg.modl.proto.modl.v1.LiveRuleTestRequest;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.TestAiConnectionRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;

class SettingsChangeInvalidationTest {
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final SettingsChangeInvalidation invalidation = new SettingsChangeInvalidation(new SettingsInvalidationPublisher(realtime));
    private final Server server = TestServers.server("modl", "owner@example.com");

    @Test
    void aSuccessfulChangeTellsOtherPanels() {
        invalidation.afterCompletion(request("PUT", "/v1/panel/settings/storage/limits"), response(200), new Object(), null);

        verify(realtime, times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_SETTINGS);
    }

    @Test
    void readsAndRefusedChangesStaySilent() {
        invalidation.afterCompletion(request("GET", "/v1/panel/settings/storage"), response(200), new Object(), null);
        invalidation.afterCompletion(request("PATCH", "/v1/panel/settings/storage/limits"), response(409), new Object(), null);
        invalidation.afterCompletion(request("PATCH", "/v1/panel/settings/storage/limits"), response(200), new Object(),
            new IllegalStateException("failed"));

        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_SETTINGS);
    }

    @Test
    void probesAndUploadsThatChangeNoSettingsStaySilent() throws NoSuchMethodException {
        invalidation.afterCompletion(request("POST", "/v1/panel/settings/ai/models"), response(200),
            handler(PanelAiSettingsController.class, "listModels", ListAiModelsRequest.class), null);
        invalidation.afterCompletion(request("POST", "/v1/panel/settings/upload-icon"), response(200),
            handler(PanelSettingsController.class, "uploadIcon", MultipartFile.class, String.class, HttpServletRequest.class), null);
        invalidation.afterCompletion(request("POST", "/v1/panel/settings/public-theme/background"), response(200),
            handler(PanelPublicThemeController.class, "uploadBackground", MultipartFile.class, HttpServletRequest.class), null);
        invalidation.afterCompletion(request("POST", "/v1/panel/settings/live-moderation/test"), response(200),
            handler(PanelLiveModerationController.class, "test", LiveRuleTestRequest.class), null);

        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_SETTINGS);
    }

    @Test
    void theAiConnectionTestStillTellsOtherPanelsBecauseItRecordsTheRequestShape() throws NoSuchMethodException {
        invalidation.afterCompletion(request("POST", "/v1/panel/settings/ai/test"), response(200),
            handler(PanelAiSettingsController.class, "testConnection", TestAiConnectionRequest.class), null);

        verify(realtime, times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_SETTINGS);
    }

    private static HandlerMethod handler(Class<?> controller, String name, Class<?>... parameterTypes) throws NoSuchMethodException {
        Method method = controller.getMethod(name, parameterTypes);
        return new HandlerMethod(mock(controller), method);
    }

    private MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setAttribute(RequestAttribute.SERVER, server);
        return request;
    }

    private static MockHttpServletResponse response(int status) {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(status);
        return response;
    }
}
