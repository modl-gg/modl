package gg.modl.backend.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.settings.controller.SettingsChangeInvalidation;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.ControllerRoutes.Route;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

class SettingsChangeWebConfigTest {
    private static final Set<RequestMethod> WRITES =
        Set.of(RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE);

    @Test
    void everyWriteOfTheSettingsAndTheUpdatesIsWatched() throws ClassNotFoundException {
        List<String> writes = writesBelow(RESTMappingV1.PANEL_SETTINGS, RESTMappingV1.PANEL_UPDATES);

        assertThat(writes).anyMatch(path -> path.startsWith(RESTMappingV1.PANEL_SETTINGS))
            .anyMatch(path -> path.startsWith(RESTMappingV1.PANEL_UPDATES))
            .allMatch(this::isWatched);
    }

    @Test
    void writesOutsideTheSettingsAreNotWatched() throws ClassNotFoundException {
        assertThat(writesBelow(RESTMappingV1.PANEL_TICKETS)).isNotEmpty().noneMatch(this::isWatched);
    }

    private boolean isWatched(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(RequestMethod.PUT.name(), path);
        ServletRequestPathUtils.parseAndCache(request);
        return registered().stream().anyMatch(interceptor -> interceptor.matches(request));
    }

    private static List<MappedInterceptor> registered() {
        ExposedRegistry registry = new ExposedRegistry();
        new SettingsChangeWebConfig(mock(SettingsChangeInvalidation.class)).addInterceptors(registry);
        return registry.getInterceptors().stream().map(MappedInterceptor.class::cast).toList();
    }

    private static List<String> writesBelow(String... parents) throws ClassNotFoundException {
        return ControllerRoutes.everyController(handler -> true).stream()
            .filter(route -> route.methods().stream().anyMatch(WRITES::contains))
            .map(Route::path)
            .filter(path -> Arrays.stream(parents).anyMatch(parent -> path.equals(parent) || path.startsWith(parent + "/")))
            .toList();
    }

    private static final class ExposedRegistry extends InterceptorRegistry {
        @Override
        public List<Object> getInterceptors() {
            return super.getInterceptors();
        }
    }
}
