package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Message;
import gg.modl.backend.infrastructure.proto.ProtoMessages;
import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.support.ControllerRoutes;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;

class RequestBodyLimitsTest {
    private static final String GOLDEN = "/golden/request-body-limits.txt";
    private static final Set<RequestMethod> READS = Set.of(RequestMethod.GET, RequestMethod.HEAD, RequestMethod.OPTIONS);
    private static final int TICKET_FORMS = 5;
    private static final int LARGEST_TICKET_FORM_BYTES = 512 * 1024;
    private static final Map<String, Long> ALSO_LIMITED_BY_THEIR_SERVICE = Map.of(
        "PATCH /v1/panel/settings/ticket-forms", (long) TICKET_FORMS * LARGEST_TICKET_FORM_BYTES);
    private static final String LARGEST_V2_PLAYER =
        "{\"uuid\":\"0f8fad5b-d9cb-469f-a165-70867728950e\",\"username\":\"SixteenCharsLong\","
            + "\"ipAddress\":\"2001:0db8:85a3:0000:0000:8a2e:0370:7334\"},";

    @Test
    void everyRouteThatTakesABodyHasADecidedLimit() throws Exception {
        List<String> decided = ControllerRoutes.everyController(handler -> true).stream()
            .flatMap(route -> route.methods().stream()
                .filter(method -> !READS.contains(method))
                .map(method -> method + " " + route.path() + " " + decisionFor(method.name(), route.path())))
            .sorted()
            .toList();

        assertThat(decided).isEqualTo(golden());
    }

    @Test
    void theLargestRequestTheValidatorsAcceptFits() throws Exception {
        for (BodyRoute route : protobufRoutes()) {
            BodyLimit limit = limitOf(route.method(), route.path());
            LargestMessage.Size largest = new LargestMessage().of(descriptorOf(route.type()));

            long bytes = ALSO_LIMITED_BY_THEIR_SERVICE.getOrDefault(route.line(), largest.bytes());
            assertThat(bytes).as(route.line() + " bytes").isLessThanOrEqualTo(limit.maxBytes());
            if (!ALSO_LIMITED_BY_THEIR_SERVICE.containsKey(route.line())) {
                assertThat(largest.values()).as(route.line() + " values").isLessThanOrEqualTo(limit.maxValues());
            }
        }
    }

    @Test
    void aFullSyncFromAnOlderPluginFits() {
        BodyLimit limit = limitOf("POST", "/v2/minecraft/players/sync");
        long players = RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX;

        assertThat(players * LARGEST_V2_PLAYER.length()).isLessThan(limit.maxBytes());
        assertThat(players * LARGEST_V2_PLAYER.chars().filter(character -> character == ',' || character == '{').count())
            .isLessThan(limit.maxValues());
    }

    @Test
    void theLoginRoutesExist() throws Exception {
        List<String> paths = ControllerRoutes.everyController(handler -> true).stream().map(ControllerRoutes.Route::path).toList();

        assertThat(paths).containsAll(RESTMappingV3.MINECRAFT_LOGIN_ROUTES);
    }

    private static String decisionFor(String method, String path) {
        ClassifiedRoute route = RouteGroups.classifyPath(path);
        if (RequestBodyLimits.streams(route, method)) {
            return "streamed";
        }
        BodyLimit limit = RequestBodyLimits.of(route, method);
        return limit.maxBytes() + " bytes " + limit.maxValues() + " values";
    }

    private static BodyLimit limitOf(String method, String path) {
        return RequestBodyLimits.of(RouteGroups.classifyPath(path), method);
    }

    private static Descriptor descriptorOf(Class<?> type) {
        return ProtoMessages.defaultInstance(type.asSubclass(Message.class)).getDescriptorForType();
    }

    private static List<BodyRoute> protobufRoutes() throws ClassNotFoundException {
        Map<String, Class<?>> bodies = new HashMap<>();
        List<ControllerRoutes.Route> routes = ControllerRoutes.everyController(handler -> {
            Optional<Class<?>> body = bodyOf(handler).filter(Message.class::isAssignableFrom);
            body.ifPresent(type -> bodies.put(handler.getDeclaringClass().getSimpleName() + "." + handler.getName(), type));
            return body.isPresent();
        });
        return routes.stream()
            .flatMap(route -> route.methods().stream()
                .map(method -> new BodyRoute(method.name(), route.path(), Objects.requireNonNull(bodies.get(route.handler())))))
            .toList();
    }

    private static Optional<Class<?>> bodyOf(Method handler) {
        return Arrays.stream(handler.getParameters())
            .filter(parameter -> parameter.isAnnotationPresent(RequestBody.class))
            .<Class<?>>map(Parameter::getType)
            .findFirst();
    }

    private static List<String> golden() throws IOException {
        try (InputStream input = RequestBodyLimitsTest.class.getResourceAsStream(GOLDEN)) {
            return new String(Objects.requireNonNull(input, GOLDEN).readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    private record BodyRoute(String method, String path, Class<?> type) {
        private String line() {
            return method + " " + path;
        }
    }
}
