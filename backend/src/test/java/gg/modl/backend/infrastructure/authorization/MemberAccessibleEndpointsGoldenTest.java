package gg.modl.backend.infrastructure.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.support.ControllerRoutes;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

class MemberAccessibleEndpointsGoldenTest {
    private static final String GOLDEN = "/golden/member-endpoints.txt";

    @Test
    void theEndpointsOpenToBehindProxyKeysArePinned() throws IOException, ClassNotFoundException {
        List<ControllerRoutes.Route> routes = ControllerRoutes.everyController(MemberAccessibleEndpointsGoldenTest::isMemberAccessible);

        assertThat(ControllerRoutes.sortedLines(routes)).containsExactlyElementsOf(golden());
    }

    @Test
    void everyMethodAndPathOfAHandlerIsListed() {
        List<ControllerRoutes.Route> routes = ControllerRoutes.of(SeveralRoutes.class, MemberAccessibleEndpointsGoldenTest::isMemberAccessible);

        assertThat(ControllerRoutes.sortedLines(routes)).containsExactly(
            "GET /a/x", "GET /a/y", "GET /b/x", "GET /b/y",
            "POST /a/x", "POST /a/y", "POST /b/x", "POST /b/y");
    }

    @Test
    void aHandlerWithoutAnHttpMethodIsRefused() {
        List<ControllerRoutes.Route> routes = ControllerRoutes.of(AnyMethod.class, MemberAccessibleEndpointsGoldenTest::isMemberAccessible);

        assertThatThrownBy(() -> ControllerRoutes.sortedLines(routes))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("AnyMethod.open");
    }

    @RequestMapping({"/a", "/b"})
    static class SeveralRoutes {
        @MemberAccessible
        @RequestMapping(method = {RequestMethod.GET, RequestMethod.POST}, path = {"/x", "/y"})
        void open() {
        }
    }

    static class AnyMethod {
        @MemberAccessible
        @RequestMapping("/any")
        void open() {
        }
    }

    private static boolean isMemberAccessible(Method method) {
        return AnnotatedElementUtils.hasAnnotation(method, MemberAccessible.class);
    }

    private static List<String> golden() throws IOException {
        try (InputStream input = MemberAccessibleEndpointsGoldenTest.class.getResourceAsStream(GOLDEN)) {
            return new String(Objects.requireNonNull(input).readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                .sorted()
                .toList();
        }
    }
}
