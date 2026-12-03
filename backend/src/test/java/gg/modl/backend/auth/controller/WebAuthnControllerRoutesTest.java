package gg.modl.backend.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;

class WebAuthnControllerRoutesTest {

    @Test
    void anonymousPasskeySignInStartsOnlyWithoutAnAddress() {
        List<String> postRoutes = Arrays.stream(WebAuthnController.class.getDeclaredMethods())
            .map(method -> method.getAnnotation(PostMapping.class))
            .filter(Objects::nonNull)
            .flatMap(mapping -> Arrays.stream(mapping.value()))
            .toList();

        assertThat(postRoutes).contains("/login/start", "/login/verify").doesNotContain("/login/options");
    }
}
