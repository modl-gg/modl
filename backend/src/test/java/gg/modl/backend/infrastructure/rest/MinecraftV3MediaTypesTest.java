package gg.modl.backend.infrastructure.rest;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.proto.modl.v1.SimpleResponse;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

class MinecraftV3MediaTypesTest {
    @Test
    void everyRouteTakesAndAnswersOnlyBinaryProtobuf() throws ClassNotFoundException {
        List<String> checked = handlersUnderV3(ControllerRoutes.everyController(method -> true));
        List<String> offenders = handlersUnderV3(ControllerRoutes.everyController(MinecraftV3MediaTypesTest::allowsAnotherMediaType));

        assertThat(checked).contains("MinecraftPunishmentV3Controller.createPunishment", "MinecraftPlayerV3Controller.getOnlinePlayers");
        assertThat(offenders).isEmpty();
    }

    @Test
    void eachMissingHalfIsReported() {
        assertThat(handlersUnderV3(ControllerRoutes.of(BrokenRoutes.class, MinecraftV3MediaTypesTest::allowsAnotherMediaType)))
            .containsExactlyInAnyOrder("BrokenRoutes.takesAnything", "BrokenRoutes.takesJsonToo", "BrokenRoutes.answersAnything");
    }

    private static List<String> handlersUnderV3(List<ControllerRoutes.Route> routes) {
        return routes.stream()
            .filter(route -> route.path().startsWith(RESTMappingV3.PREFIX + "/"))
            .map(ControllerRoutes.Route::handler)
            .distinct()
            .toList();
    }

    private static boolean allowsAnotherMediaType(Method handler) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
        return (takesBody(handler) && !isOnlyProtobuf(mapping.consumes()))
            || (answersBody(handler) && !isOnlyProtobuf(mapping.produces()));
    }

    private static boolean takesBody(Method handler) {
        return Arrays.stream(handler.getParameters()).anyMatch(parameter -> parameter.isAnnotationPresent(RequestBody.class));
    }

    private static boolean answersBody(Method handler) {
        ResolvableType returned = ResolvableType.forMethodReturnType(handler);
        Class<?> body = ResponseEntity.class.equals(returned.resolve()) ? returned.getGeneric().resolve() : returned.resolve();
        return !void.class.equals(body) && !Void.class.equals(body);
    }

    private static boolean isOnlyProtobuf(String[] mediaTypes) {
        return List.of(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE).equals(List.of(mediaTypes));
    }

    @RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/media-types-test")
    private static final class BrokenRoutes {
        @PostMapping(value = "/takes-anything", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
        public SimpleResponse takesAnything(@RequestBody SimpleResponse body) {
            return body;
        }

        @PostMapping(value = "/takes-json-too", consumes = {ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE, "application/json"})
        public ResponseEntity<Void> takesJsonToo(@RequestBody SimpleResponse body) {
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/answers-anything")
        public ResponseEntity<SimpleResponse> answersAnything() {
            return ResponseEntity.ok(SimpleResponse.getDefaultInstance());
        }

        @PostMapping(value = "/correct", consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
            produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
        public ResponseEntity<SimpleResponse> correct(@RequestBody SimpleResponse body) {
            return ResponseEntity.ok(body);
        }

        @PostMapping(value = "/no-answer", consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
        public ResponseEntity<Void> noAnswer(@RequestBody SimpleResponse body) {
            return ResponseEntity.noContent().build();
        }
    }
}
