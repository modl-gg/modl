package gg.modl.backend.infrastructure.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

class MemberAccessibleEndpointsGoldenTest {
    private static final String GOLDEN = "/golden/member-endpoints.txt";

    @Test
    void theEndpointsOpenToBehindProxyKeysArePinned() throws IOException, ClassNotFoundException {
        assertThat(memberAccessibleEndpoints()).containsExactlyElementsOf(golden());
    }

    @Test
    void everyMethodAndPathOfAHandlerIsListed() {
        assertThat(endpointLines(SeveralRoutes.class).stream().sorted().toList()).containsExactly(
            "GET /a/x", "GET /a/y", "GET /b/x", "GET /b/y",
            "POST /a/x", "POST /a/y", "POST /b/x", "POST /b/y");
    }

    @Test
    void aHandlerWithoutAnHttpMethodIsRefused() {
        assertThatThrownBy(() -> endpointLines(AnyMethod.class))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("AnyMethod.open");
    }

    private static List<String> memberAccessibleEndpoints() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> endpoints = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("gg.modl.backend")) {
            endpoints.addAll(endpointLines(Class.forName(candidate.getBeanClassName())));
        }
        return endpoints.stream().sorted().toList();
    }

    private static List<String> endpointLines(Class<?> controller) {
        RequestMapping prefix = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        List<String> classPaths = prefix == null ? List.of("") : pathsOrRoot(prefix.path());
        List<String> lines = new ArrayList<>();
        for (Method method : controller.getDeclaredMethods()) {
            if (!AnnotatedElementUtils.hasAnnotation(method, MemberAccessible.class)) continue;
            String handler = controller.getSimpleName() + "." + method.getName();
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null || mapping.method().length == 0) {
                throw new IllegalStateException(handler + " is member accessible without an explicit HTTP method");
            }
            for (RequestMethod httpMethod : mapping.method()) {
                for (String classPath : classPaths) {
                    for (String methodPath : pathsOrRoot(mapping.path())) {
                        lines.add(httpMethod + " " + classPath + methodPath);
                    }
                }
            }
        }
        return lines;
    }

    private static List<String> pathsOrRoot(String[] paths) {
        return paths.length == 0 ? List.of("") : List.of(paths);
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

    private static List<String> golden() throws IOException {
        try (InputStream input = MemberAccessibleEndpointsGoldenTest.class.getResourceAsStream(GOLDEN)) {
            return new String(Objects.requireNonNull(input).readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                .sorted()
                .toList();
        }
    }
}
