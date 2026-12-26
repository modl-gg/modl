package gg.modl.backend.infrastructure.ratelimit;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV2;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.instance.MinecraftCredential;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

@Component
@RequiredArgsConstructor
public class RateLimitConfig {

    private static final String ACCOUNT_KEY_PREFIX = "account:";
    private static final String CREDENTIAL_KEY_PREFIX = "credential:";

    private final BucketPool bucketPool;

    private static final Set<String> READS = Set.of("GET", "HEAD");
    private static final Set<String> POST = Set.of("POST");
    private static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> IMPORT_WORK_STARTS = Set.of(
        RESTMappingV1.PANEL_SETUP_IMPORT + "/upload",
        RESTMappingV1.PANEL_SETUP_IMPORT + "/download",
        RESTMappingV1.PANEL_SETUP_IMPORT + "/start",
        RESTMappingV1.PANEL_SETUP_IMPORT + "/resume"
    );
    private static final List<String> PUBLIC_UPLOAD_PREFIXES = List.of(
        RESTMappingV1.PUBLIC_MEDIA + "/", RESTMappingV1.PUBLIC_EVIDENCE_UPLOAD + "/"
    );
    private static final List<PathRule> PREFIX_RULES = List.of(
        new PathRule(RESTMappingV1.MINECRAFT_PANEL + "/", RateLimitTier.MINECRAFT_PANEL_LINK),
        new PathRule(RESTMappingV1.PREFIX_MINECRAFT + "/", RateLimitTier.MINECRAFT_STANDARD),
        new PathRule(RESTMappingV2.PREFIX_MINECRAFT + "/", RateLimitTier.MINECRAFT_STANDARD),
        new PathRule(RESTMappingV3.PREFIX_MINECRAFT + "/", RateLimitTier.MINECRAFT_STANDARD)
    );
    private static final Map<String, RateLimitTier> EXACT_PATH_RULES = Map.ofEntries(
        Map.entry(RESTMappingV3.PREFIX_MINECRAFT + "/players/login-check", RateLimitTier.MINECRAFT_LOGIN),
        Map.entry(RESTMappingV3.PREFIX_MINECRAFT + "/players/join", RateLimitTier.MINECRAFT_LOGIN),
        Map.entry(RESTMappingV3.MINECRAFT_VOICE_SEGMENTS, RateLimitTier.LIVE_SEGMENT),
        Map.entry(RESTMappingV1.PUBLIC_SETUP + "/claim", RateLimitTier.SETUP_CLAIM),
        Map.entry(RESTMappingV1.PUBLIC_SETUP + "/sign-in", RateLimitTier.SETUP_CLAIM),
        Map.entry(RESTMappingV1.PANEL_SETUP + "/public-url/check", RateLimitTier.PANEL_HEAVY),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/mail/test", RateLimitTier.MAIL_TEST),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/ai/models", RateLimitTier.AI_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/ai/test", RateLimitTier.AI_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/transcription/models", RateLimitTier.AI_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/transcription/test", RateLimitTier.CAPABILITY_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/screening/models", RateLimitTier.AI_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/screening/test", RateLimitTier.CAPABILITY_PROBE),
        Map.entry(RESTMappingV1.PANEL_SETTINGS + "/player-addresses/test", RateLimitTier.IP_LOOKUP_TEST),
        Map.entry(RESTMappingV1.PANEL_SETTINGS_LIVE_MODERATION + "/test", RateLimitTier.LIVE_RULE_TEST),
        Map.entry(RESTMappingV1.PANEL_SETTINGS_DATABASE + "/test", RateLimitTier.DATABASE_TEST),
        Map.entry(RESTMappingV1.PANEL_SETTINGS_DATABASE + "/move", RateLimitTier.DATABASE_MOVE),
        Map.entry(RESTMappingV1.PANEL_UPDATES + "/check", RateLimitTier.UPDATE_CHECK),
        Map.entry(RESTMappingV1.PANEL_UPDATES + "/install", RateLimitTier.UPDATE_INSTALL),
        Map.entry(RESTMappingV1.PUBLIC_STAFF + "/invitations/accept", RateLimitTier.INVITATION_ACCEPT),
        Map.entry(RESTMappingV1.PUBLIC_STAFF + "/invitations/inspect", RateLimitTier.INVITATION_ACCEPT),
        Map.entry(RESTMappingV1.PANEL_AUTH_PASSWORD_LOGIN, RateLimitTier.AUTH_PASSWORD),
        Map.entry(RESTMappingV1.PANEL_AUTH_PASSWORD_RESET, RateLimitTier.AUTH_PASSWORD),
        Map.entry(RESTMappingV1.PANEL_AUTH_PASSWORD, RateLimitTier.AUTH_PASSWORD),
        Map.entry(RESTMappingV1.PANEL_AUTH_EMAIL, RateLimitTier.AUTH_PASSWORD),
        Map.entry(RESTMappingV1.PANEL_AUTH_PASSWORD_RESET_INSPECT, RateLimitTier.AUTH),
        Map.entry(RESTMappingV1.PANEL_AUTH_SECOND_FACTOR_SIGN_IN, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_TOTP, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_TOTP_CONFIRM, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_TOTP_DISABLE, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_TOTP_RECOVERY_CODES, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_WEBAUTHN_REGISTER_OPTIONS, RateLimitTier.AUTH_SECOND_FACTOR),
        Map.entry(RESTMappingV1.PANEL_AUTH_LOGIN_LINK, RateLimitTier.AUTH_LOGIN_LINK),
        Map.entry(RESTMappingV1.PANEL_AUTH_SEND_EMAIL_CODE, RateLimitTier.AUTH_SEND_CODE),
        Map.entry(RESTMappingV1.PANEL_AUTH_EMAIL_CHANGE_SEND_CODE, RateLimitTier.AUTH_SEND_CODE),
        Map.entry(RESTMappingV1.PANEL_AUTH_REAUTHENTICATION_CODE, RateLimitTier.AUTH_SEND_CODE),
        Map.entry(RESTMappingV1.PANEL_ACCOUNT + "/minecraft-link", RateLimitTier.ACCOUNT_MINECRAFT_LINK)
    );
    private static final PathContainer.Options DECODED_PATH = PathContainer.Options.create('/', false);
    private static final String CHILDREN = "/**";
    private static final List<RouteRule> PANEL_RULES = List.of(
        rule(POST, RESTMappingV1.PANEL_REPLAYS + "/{replayId}/shares", RateLimitTier.MEDIA_SHARE_CREATE),
        rule(POST, RESTMappingV1.PANEL_VOICE_CLIPS + "/{clipId}/shares", RateLimitTier.MEDIA_SHARE_CREATE),
        rule(READS, RESTMappingV1.PANEL_DASHBOARD + CHILDREN, RateLimitTier.PANEL_FEED),
        rule(READS, RESTMappingV1.PANEL_TICKET_SUBSCRIPTIONS + "/assigned-updates", RateLimitTier.PANEL_FEED),
        rule(READS, RESTMappingV1.PANEL_AUDIT + CHILDREN, RateLimitTier.PANEL_AUDIT),
        rule(WRITES, RESTMappingV1.PANEL_AUDIT + CHILDREN, RateLimitTier.PANEL_AUDIT),
        rule(READS, RESTMappingV1.PANEL_ANALYTICS + CHILDREN, RateLimitTier.PANEL_AUDIT),
        rule(WRITES, RESTMappingV1.PANEL_SETTINGS + CHILDREN, RateLimitTier.PANEL_HEAVY),
        rule(WRITES, RESTMappingV1.PANEL_UPDATES + "/settings", RateLimitTier.PANEL_HEAVY),
        rule(WRITES, RESTMappingV1.PANEL_STAFF + "/invite", RateLimitTier.PANEL_HEAVY),
        rule(WRITES, RESTMappingV1.PANEL_STAFF_SECURITY + CHILDREN, RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_PLAYERS + "/{uuid}/find-linked", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_PLAYERS + "/{uuid}/punishments/{punishmentId}/tickets", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_TICKETS + "/bulk", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_TICKETS + "/{id}/notes", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_TICKETS + "/{id}/tags", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_TICKETS + "/{id}/ai-suggestion/{decision}", RateLimitTier.PANEL_HEAVY),
        rule(POST, RESTMappingV1.PANEL_TICKETS + "/{id}/automod-episodes/{episodeId}/{decision}", RateLimitTier.PANEL_HEAVY)
    );
    private static final List<PathPattern> PUBLIC_SHARED_FILES = List.of(
        PathPatternParser.defaultInstance.parse(RESTMappingV1.PUBLIC_SHARED_REPLAYS + "/{token}/file"),
        PathPatternParser.defaultInstance.parse(RESTMappingV1.PUBLIC_SHARED_VOICE_CLIPS + "/{token}/file"));
    private static final List<PathPattern> CREDENTIAL_EXCHANGES = RESTMappingV1.PANEL_AUTH_CREDENTIAL_EXCHANGES.stream()
        .map(PathPatternParser.defaultInstance::parse)
        .toList();

    public Bucket resolveBucket(String clientKey, RateLimitTier tier) {
        return bucketPool.resolveBucket(tier.bucketSpec(), clientKey);
    }

    public Bucket clientBucket(RateLimitTier tier, String clientIp) {
        return resolveBucket(clientIp, tier.clientStageTier());
    }

    public Optional<Bucket> credentialBucket(RateLimitTier tier, @Nullable MinecraftCredential credential) {
        if (!tier.isCredentialScoped() || credential == null) {
            return Optional.empty();
        }
        return Optional.of(resolveBucket(CREDENTIAL_KEY_PREFIX + credential.rateLimitIdentity(), tier));
    }

    public Optional<Bucket> accountBucket(RateLimitTier tier, @Nullable String accountEmail, String clientIp) {
        if (!tier.isAccountScoped()) {
            return Optional.empty();
        }
        return Optional.of(resolveBucket(accountEmail == null ? clientIp : ACCOUNT_KEY_PREFIX + accountEmail, tier));
    }

    public RateLimitTier getTierFor(ClassifiedRoute route, String method) {
        String path = route.path();
        RateLimitTier exact = EXACT_PATH_RULES.get(path);
        if (exact != null) {
            return exact;
        }

        if (route.isChildOf(RESTMappingV1.PANEL_SETUP_IMPORT) || path.equals(RESTMappingV1.PANEL_SETUP_IMPORT)) {
            return importTier(path, method);
        }

        for (PathRule rule : PREFIX_RULES) {
            if (path.startsWith(rule.prefix())) {
                return rule.tier();
            }
        }

        if (route.isStorageObject()) {
            return isWriteMethod(method) ? RateLimitTier.STORAGE_OBJECT_UPLOAD : RateLimitTier.STORAGE_OBJECT_READ;
        }

        if (isCredentialExchange(path)) {
            return RateLimitTier.AUTH;
        }

        if (route.isChildOf(RESTMappingV1.PREFIX_PANEL)) {
            return resolvePanelTier(path, method);
        }

        if (route.isChildOf(RESTMappingV1.PREFIX_PUBLIC)) {
            return resolvePublicTier(path, method);
        }

        return RateLimitTier.PANEL_STANDARD;
    }

    private static RateLimitTier importTier(String path, String method) {
        if ("GET".equalsIgnoreCase(method)) {
            return RateLimitTier.IMPORT_STATUS;
        }
        if ("PUT".equalsIgnoreCase(method) && path.equals(RESTMappingV1.PANEL_SETUP_IMPORT + "/upload")) {
            return RateLimitTier.IMPORT_UPLOAD;
        }
        if (IMPORT_WORK_STARTS.contains(path)) {
            return RateLimitTier.IMPORT_START;
        }
        return RateLimitTier.IMPORT_ACTION;
    }

    private static boolean isCredentialExchange(String path) {
        return matchesAny(CREDENTIAL_EXCHANGES, path);
    }

    private static RateLimitTier resolvePanelTier(String path, String method) {
        String upperMethod = method.toUpperCase(Locale.ROOT);
        PathContainer container = PathContainer.parsePath(path, DECODED_PATH);
        for (RouteRule rule : PANEL_RULES) {
            if (rule.matches(upperMethod, container)) {
                return rule.tier();
            }
        }
        return RateLimitTier.PANEL_STANDARD;
    }

    private static RouteRule rule(Set<String> methods, String pattern, RateLimitTier tier) {
        return new RouteRule(methods, PathPatternParser.defaultInstance.parse(pattern), tier);
    }

    private RateLimitTier resolvePublicTier(String path, String method) {
        if (!isWriteMethod(method) && matchesAny(PUBLIC_SHARED_FILES, path)) {
            return RateLimitTier.PUBLIC_SHARED_FILE;
        }
        if (isWriteMethod(method) && PUBLIC_UPLOAD_PREFIXES.stream().anyMatch(path::startsWith)) {
            return RateLimitTier.PUBLIC_MEDIA_UPLOAD;
        }
        if (path.startsWith(RESTMappingV1.PUBLIC_APPEALS) && isWriteMethod(method)
            && (path.contains("/verify") || path.contains("/request-verification"))) {
            return RateLimitTier.PUBLIC_TICKET_VERIFY;
        }
        if (path.startsWith(RESTMappingV1.PUBLIC_TICKETS) && isWriteMethod(method)) {
            if (path.contains("/verify") || path.contains("/request-verification")) {
                return RateLimitTier.PUBLIC_TICKET_VERIFY;
            }
            if (path.equals(RESTMappingV1.PUBLIC_TICKETS)) {
                return RateLimitTier.PUBLIC_TICKET_CREATE;
            }
            return RateLimitTier.PUBLIC_TICKET_INTERACT;
        }
        if (path.startsWith(RESTMappingV1.PUBLIC_APPEALS) && isWriteMethod(method)) {
            return RateLimitTier.PUBLIC_HEAVY;
        }
        return RateLimitTier.PUBLIC_STANDARD;
    }

    private static boolean matchesAny(List<PathPattern> patterns, String path) {
        PathContainer container = PathContainer.parsePath(path, DECODED_PATH);
        return patterns.stream().anyMatch(pattern -> pattern.matches(container));
    }

    private static boolean isWriteMethod(String method) {
        return WRITES.contains(method.toUpperCase(Locale.ROOT));
    }

    public enum RateLimitTier {
        MINECRAFT_LOGIN(20000, Duration.ofMinutes(1), RateLimitScope.CREDENTIAL),
        MINECRAFT_STANDARD(6000, Duration.ofMinutes(1), RateLimitScope.CREDENTIAL),
        MINECRAFT_PANEL_LINK(300, Duration.ofMinutes(1), RateLimitScope.CREDENTIAL),
        LIVE_SEGMENT(120, Duration.ofMinutes(1), RateLimitScope.CREDENTIAL),
        MINECRAFT_CLIENT_CEILING(30000, Duration.ofMinutes(1)),
        MINECRAFT_FAILED_CREDENTIAL(1000, Duration.ofMinutes(1)),
        PANEL_STANDARD(300, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        PANEL_HEAVY(20, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        PANEL_AUDIT(200, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        PANEL_FEED(200, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        PANEL_CLIENT_CEILING(1200, Duration.ofMinutes(1)),
        PUBLIC_STANDARD(60, Duration.ofMinutes(1)),
        PUBLIC_HEAVY(10, Duration.ofMinutes(1)),
        PUBLIC_MEDIA_UPLOAD(30, Duration.ofMinutes(1)),
        PUBLIC_TICKET_CREATE(2, Duration.ofMinutes(1)),
        PUBLIC_TICKET_INTERACT(10, Duration.ofMinutes(1)),
        PUBLIC_TICKET_VERIFY(10, Duration.ofMinutes(1)),
        PUBLIC_SHARED_FILE(30, Duration.ofMinutes(10)),
        STORAGE_OBJECT_READ(600, Duration.ofMinutes(1)),
        STORAGE_OBJECT_UPLOAD(30, Duration.ofMinutes(1)),
        SETUP_CLAIM(10, Duration.ofMinutes(1)),
        MAIL_TEST(5, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        AI_PROBE(10, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        CAPABILITY_PROBE(5, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        IP_LOOKUP_TEST(5, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        LIVE_RULE_TEST(10, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        DATABASE_TEST(5, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        DATABASE_MOVE(5, Duration.ofMinutes(10), RateLimitScope.ACCOUNT),
        UPDATE_CHECK(6, Duration.ofHours(1), RateLimitScope.ACCOUNT),
        UPDATE_INSTALL(3, Duration.ofHours(1), RateLimitScope.ACCOUNT),
        IMPORT_STATUS(120, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        IMPORT_UPLOAD(600, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        IMPORT_START(10, Duration.ofMinutes(10), RateLimitScope.ACCOUNT),
        IMPORT_ACTION(30, Duration.ofMinutes(1), RateLimitScope.ACCOUNT),
        INVITATION_ACCEPT(10, Duration.ofMinutes(1)),
        AUTH(20, Duration.ofMinutes(1)),
        AUTH_SEND_CODE(2, Duration.ofMinutes(1)),
        AUTH_LOGIN_LINK(10, Duration.ofMinutes(1)),
        AUTH_PASSWORD(10, Duration.ofMinutes(1)),
        AUTH_SECOND_FACTOR(10, Duration.ofMinutes(1)),
        ACCOUNT_MINECRAFT_LINK(10, Duration.ofMinutes(1)),
        MEDIA_SHARE_CREATE(30, Duration.ofHours(1), RateLimitScope.ACCOUNT);

        private final BucketSpec bucketSpec;
        private final RateLimitScope scope;

        RateLimitTier(int capacity, Duration refillDuration) {
            this(capacity, refillDuration, RateLimitScope.CLIENT);
        }

        RateLimitTier(int capacity, Duration refillDuration, RateLimitScope scope) {
            this.bucketSpec = new BucketSpec(name(), capacity, refillDuration);
            this.scope = scope;
        }

        public boolean isAccountScoped() {
            return scope == RateLimitScope.ACCOUNT;
        }

        public boolean isCredentialScoped() {
            return scope == RateLimitScope.CREDENTIAL;
        }

        public boolean isIdentityScoped() {
            return scope != RateLimitScope.CLIENT;
        }

        RateLimitTier clientStageTier() {
            return switch (scope) {
                case ACCOUNT -> PANEL_CLIENT_CEILING;
                case CREDENTIAL -> MINECRAFT_CLIENT_CEILING;
                case CLIENT -> this;
            };
        }

        public BucketSpec bucketSpec() {
            return bucketSpec;
        }

        public int getCapacity() {
            return bucketSpec.capacity();
        }
    }

    private enum RateLimitScope {
        CLIENT,
        ACCOUNT,
        CREDENTIAL
    }

    private record PathRule(String prefix, RateLimitTier tier) {}

    private record RouteRule(Set<String> methods, PathPattern pattern, RateLimitTier tier) {
        private boolean matches(String method, PathContainer path) {
            return methods.contains(method) && pattern.matches(path);
        }
    }
}
