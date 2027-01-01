package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV2;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import java.util.List;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

final class RequestBodyLimits {
    private static final int KIB = 1024;
    private static final int MIB = 1024 * KIB;
    static final BodyLimit PUBLIC = new BodyLimit(64L * KIB, 1_000);
    static final BodyLimit PANEL = new BodyLimit(256L * KIB, 10_000);
    static final BodyLimit PLUGIN = new BodyLimit(2L * MIB, 50_000);
    private static final BodyLimit CONVERSATION = new BodyLimit(256L * KIB, 5_000);
    private static final BodyLimit FORM = new BodyLimit(MIB, 5_000);
    private static final BodyLimit DOCUMENT = new BodyLimit(MIB, 50_000);
    private static final BodyLimit SETTINGS = new BodyLimit(4L * MIB, 50_000);
    private static final BodyLimit SETTINGS_WITH_FORMS = new BodyLimit(10L * MIB, 50_000);
    private static final BodyLimit EVIDENCE = new BodyLimit(4L * MIB, 50_000);
    private static final BodyLimit REPLAY_LABELS = new BodyLimit(4L * MIB, 65_000);
    private static final BodyLimit SYNC = new BodyLimit(16L * MIB, 500_000);

    private static final String PATCH = "PATCH";
    private static final String POST = "POST";
    private static final String PUT = "PUT";
    private static final String CHILDREN = "/**";
    private static final PathContainer.Options DECODED_PATH = PathContainer.Options.create('/', false);
    private static final List<Rule> RULES = List.of(
        rule(POST, RESTMappingV1.PUBLIC_TICKETS, FORM),
        rule(POST, RESTMappingV1.PUBLIC_TICKETS + "/{id}/submit", FORM),
        rule(POST, RESTMappingV1.PUBLIC_TICKETS + "/{id}/replies", CONVERSATION),
        rule(POST, RESTMappingV1.PUBLIC_APPEALS, FORM),
        rule(POST, RESTMappingV1.PUBLIC_APPEALS + "/{id}/replies", CONVERSATION),
        rule(POST, RESTMappingV1.PUBLIC_EVIDENCE_UPLOAD + "/{token}/submit", CONVERSATION),
        rule(PATCH, RESTMappingV1.PANEL_TICKETS + "/{id}", DOCUMENT),
        rule(POST, RESTMappingV1.PANEL_KNOWLEDGEBASE + CHILDREN, DOCUMENT),
        rule(PUT, RESTMappingV1.PANEL_KNOWLEDGEBASE + CHILDREN, DOCUMENT),
        rule(POST, RESTMappingV1.PANEL_PLAYERS + "/{uuid}/punishments", EVIDENCE),
        rule(POST, RESTMappingV1.PANEL_REPLAYS + "/{replayId}/label", REPLAY_LABELS),
        rule(POST, RESTMappingV1.PANEL_SETUP_IMPORT + "/start", SETTINGS),
        rule(POST, RESTMappingV1.PANEL_SETTINGS + "/punishment-types", SETTINGS_WITH_FORMS),
        rule(PATCH, RESTMappingV1.PANEL_SETTINGS + "/punishment-types/{ordinal}", SETTINGS_WITH_FORMS),
        rule(POST, RESTMappingV1.PANEL_SETTINGS_LIVE_MODERATION + CHILDREN, SETTINGS_WITH_FORMS),
        rule(PUT, RESTMappingV1.PANEL_SETTINGS_LIVE_MODERATION + CHILDREN, SETTINGS_WITH_FORMS),
        rule(POST, RESTMappingV1.PANEL_SETTINGS + CHILDREN, SETTINGS),
        rule(PUT, RESTMappingV1.PANEL_SETTINGS + CHILDREN, SETTINGS),
        rule(PATCH, RESTMappingV1.PANEL_SETTINGS + CHILDREN, SETTINGS),
        rule(POST, RESTMappingV2.MINECRAFT_SYNC, SYNC),
        rule(POST, RESTMappingV3.MINECRAFT_SYNC, SYNC)
    );
    private static final List<StreamedRoute> STREAMED = List.of(
        streamed(PUT, RESTMappingV1.STORAGE_OBJECTS + CHILDREN),
        streamed(PUT, RESTMappingV1.PANEL_SETUP_IMPORT + "/upload"),
        streamed(PUT, RESTMappingV1.MINECRAFT_MIGRATION + "/jobs/{jobId}/file"),
        streamed(POST, RESTMappingV1.PANEL_SETTINGS + "/upload-icon"),
        streamed(POST, RESTMappingV1.PANEL_SETTINGS_PUBLIC_THEME + "/background")
    );

    private RequestBodyLimits() {
    }

    static boolean streams(ClassifiedRoute route, String method) {
        PathContainer path = PathContainer.parsePath(route.path(), DECODED_PATH);
        return STREAMED.stream().anyMatch(streamed -> streamed.method().equals(method) && streamed.pattern().matches(path));
    }

    static BodyLimit of(ClassifiedRoute route, String method) {
        PathContainer path = PathContainer.parsePath(route.path(), DECODED_PATH);
        return RULES.stream()
            .filter(rule -> rule.method().equals(method) && rule.pattern().matches(path))
            .map(Rule::limit)
            .findFirst()
            .orElseGet(() -> defaultOf(route));
    }

    private static BodyLimit defaultOf(ClassifiedRoute route) {
        return switch (route.group()) {
            case PANEL -> PANEL;
            case MINECRAFT -> PLUGIN;
            default -> PUBLIC;
        };
    }

    private static Rule rule(String method, String pattern, BodyLimit limit) {
        return new Rule(method, PathPatternParser.defaultInstance.parse(pattern), limit);
    }

    private static StreamedRoute streamed(String method, String pattern) {
        return new StreamedRoute(method, PathPatternParser.defaultInstance.parse(pattern));
    }

    private record Rule(String method, PathPattern pattern, BodyLimit limit) {
    }

    private record StreamedRoute(String method, PathPattern pattern) {
    }
}
