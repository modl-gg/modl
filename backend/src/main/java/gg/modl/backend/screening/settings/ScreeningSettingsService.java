package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.connection.AiCredentialRules;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.database.StaleClientVersionException;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.service.SettingsWrite;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class ScreeningSettingsService {
    public static final String NOT_READY = "SCREENING_NOT_READY";
    public static final String MANAGED_BY_CONFIG = "SCREENING_MANAGED_BY_CONFIG";
    public static final String LIMITS_INVALID = "SCREENING_LIMITS_INVALID";
    static final Set<AcknowledgementKind> ACCEPTED_ACKNOWLEDGEMENTS = EnumSet.of(AcknowledgementKind.PUBLIC_SCREENING);
    private static final String LIMITS_CHANGED = "The screening limits were changed by another user. Reload and retry.";

    private final ScreeningSettingsStore store;
    private final AiBaseUrlPolicy baseUrlPolicy;
    private final ScreeningConnectionResolver resolver;
    private final UnitOfWork unitOfWork;
    private final PanelActionAuditor auditor;
    private final AuditActors auditActors;
    private final InstanceContext instance;
    private final AiConnectScopes scopes;
    private final List<ScreeningSettingsListener> listeners;
    private final Clock clock;

    public ScreeningSettingsService(ScreeningSettingsStore store, AiBaseUrlPolicy baseUrlPolicy, CapabilityEnvironmentReader environment,
                                    UnitOfWork unitOfWork, PanelActionAuditor auditor, AuditActors auditActors, InstanceContext instance,
                                    AiConnectScopes scopes, List<ScreeningSettingsListener> listeners, Clock clock) {
        this.store = store;
        this.baseUrlPolicy = baseUrlPolicy;
        this.resolver = new ScreeningConnectionResolver(environment.read(AiCapability.SCREENING), baseUrlPolicy);
        this.unitOfWork = unitOfWork;
        this.auditor = auditor;
        this.auditActors = auditActors;
        this.instance = instance;
        this.scopes = scopes;
        this.listeners = List.copyOf(listeners);
        this.clock = clock;
    }

    public ScreeningConnectionState state() {
        return resolver.resolve(store.current());
    }

    public ScreeningSettings settings() {
        return store.current();
    }

    public ScreeningSettingsView view() {
        ScreeningSettings stored = store.current();
        ScreeningConnectionState state = resolver.resolve(stored);
        Optional<ScreeningConnection> connection = state.connection();
        Long verifiedMillis = stored.verifiedAt();
        Instant verifiedAt = verifiedMillis != null && connection.filter(used -> used.fingerprint().equals(stored.verifiedFingerprint()))
            .isPresent() ? Instant.ofEpochMilli(verifiedMillis) : null;
        AiResolvedScope scope = connection.flatMap(used -> scopes.latest(used.baseUrl()))
            .or(() -> Optional.ofNullable(stored.resolvedScope())).orElse(null);
        String guardUrl = state.kind() == ScreeningKind.GUARD_MODEL
            ? connection.map(ScreeningConnection::baseUrl).map(URI::toString).orElse(stored.guardBaseUrl())
            : stored.guardBaseUrl();
        boolean moderationKey = state.kind() == ScreeningKind.MODERATION_API
            ? connection.flatMap(ScreeningConnection::key).isPresent() : stored.moderationApiKey() != null;
        boolean guardKey = state.kind() == ScreeningKind.GUARD_MODEL
            ? connection.flatMap(ScreeningConnection::key).isPresent() : stored.guardKey() != null;
        String guardModel = state.kind() == ScreeningKind.GUARD_MODEL
            ? connection.map(ScreeningConnection::model).orElse(stored.guardModel()) : stored.guardModel();
        return new ScreeningSettingsView(state.kind(), moderationKey, guardUrl, guardKey, guardModel, verifiedAt, scope, state.managed(),
            state.readiness(), stored.effectiveLimits(), stored.limitsVersion(), stored.effectiveAcknowledgements(),
            ScreeningCatalog.categories(state.kind()));
    }

    public ScreeningSettingsView saveConnection(String actorEmail, ScreeningConnectionInput input) {
        requireNoConfiguredKind();
        Values values = values(input);
        mutate(actorEmail, current -> {
            String moderationKey = values.moderationKey() != null ? blankToNull(values.moderationKey()) : current.moderationApiKey();
            String guardUrl = values.guardUrl() != null ? blankToNull(values.guardUrl()) : current.guardBaseUrl();
            String guardKey = values.guardKey() != null ? blankToNull(values.guardKey())
                : Objects.equals(guardUrl, current.guardBaseUrl()) ? current.guardKey() : null;
            String guardModel = values.guardModel() != null ? blankToNull(values.guardModel()) : current.guardModel();
            ScreeningSettings next = current.withConnection(input.kind(), moderationKey, guardUrl, guardKey, guardModel);
            if (input.kind() != ScreeningKind.NONE && resolver.resolve(next).ready().isEmpty()) {
                throw new ValidationException("Add the required key and model first", NOT_READY);
            }
            return next;
        }, ScreeningSettingsChange::describeConnection);
        return view();
    }

    public ScreeningSettingsView deleteConnection(String actorEmail) {
        requireNoConfiguredKind();
        mutate(actorEmail, current -> current.withConnection(ScreeningKind.NONE, null, null, null, null),
            ScreeningSettingsChange::describeConnection);
        return view();
    }

    public ScreeningSettingsView updateSettings(String actorEmail, @Nullable ScreeningLimitsWrite limits,
                                                List<AcknowledgementInput> acknowledgements) {
        if (limits != null && !limits.limits().withinBounds()) {
            throw new ValidationException("The screening limits are outside their allowed ranges", LIMITS_INVALID);
        }
        String acknowledgedBy = auditActors.account(instance.instance(), actorEmail).displayName();
        Instant now = clock.instant();
        mutate(actorEmail, current -> {
            ScreeningSettings next = current.withAcknowledgements(current.effectiveAcknowledgements()
                .with(acknowledgements, ACCEPTED_ACKNOWLEDGEMENTS, acknowledgedBy, now));
            if (limits == null) {
                return next;
            }
            if (current.limitsVersion() != limits.expectedVersion()) {
                throw new StaleClientVersionException(LIMITS_CHANGED, current.limitsVersion());
            }
            return next.withLimits(limits.limits());
        }, ScreeningSettingsChange::describeSettings);
        return view();
    }

    public ScreeningConnection draft(ScreeningConnectionInput input) {
        Values values = values(input);
        ScreeningSettings stored = store.current();
        String moderationKey = values.moderationKey() != null ? blankToNull(values.moderationKey()) : stored.moderationApiKey();
        String guardUrl = values.guardUrl() != null ? blankToNull(values.guardUrl()) : stored.guardBaseUrl();
        String guardKey = values.guardKey() != null ? blankToNull(values.guardKey())
            : Objects.equals(guardUrl, stored.guardBaseUrl()) ? stored.guardKey() : null;
        String guardModel = values.guardModel() != null ? blankToNull(values.guardModel()) : stored.guardModel();
        ScreeningSettings drafted = stored.withConnection(input.kind(), moderationKey, guardUrl, guardKey, guardModel);
        ScreeningConnectionState state = resolver.environmentKind().isPresent()
            ? resolver.resolve(drafted) : resolver.effective(input.kind(), drafted);
        return state.ready().orElseThrow(() -> new ValidationException("Add the required key and model first", NOT_READY));
    }

    public void recordVerified(ScreeningConnection used, @Nullable AiResolvedScope scope) {
        long now = clock.millis();
        store.update(current -> resolver.resolve(current).ready()
            .filter(effective -> effective.fingerprint().equals(used.fingerprint()))
            .map(effective -> current.verified(used.fingerprint(), now, scope))
            .orElse(current));
    }

    private Values values(ScreeningConnectionInput input) {
        String rawUrl = input.guardBaseUrl();
        String guardUrl = rawUrl == null || rawUrl.isBlank() ? rawUrl : baseUrlPolicy.require(rawUrl.trim()).toString();
        return new Values(key(input.moderationApiKey()), guardUrl, key(input.guardKey()), model(input.guardModel()));
    }

    private void mutate(String actorEmail, UnaryOperator<ScreeningSettings> change,
                        Function<ScreeningSettingsChange, Optional<String>> audit) {
        unitOfWork.write(() -> {
            SettingsWrite<ScreeningSettings> write = store.change(change);
            audit.apply(new ScreeningSettingsChange(write.before(), write.after().data()))
                .ifPresent(description -> auditor.recordStaffAction(instance.instance(), actorEmail, description));
            unitOfWork.afterCommit(() -> listeners.forEach(ScreeningSettingsListener::screeningSettingsChanged));
        });
    }

    private void requireNoConfiguredKind() {
        Managed managed = resolver.managed();
        if (managed.any()) {
            throw new ConflictException("This setting is managed by the server configuration", MANAGED_BY_CONFIG);
        }
    }

    @Nullable
    private static String key(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim();
        if (!key.isEmpty() && !AiCredentialRules.validKey(key)) {
            throw new ValidationException("The API key contains characters that are not allowed", AiCredentialRules.KEY_INVALID);
        }
        return key;
    }

    @Nullable
    private static String model(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String model = raw.trim();
        if (!model.isEmpty() && !ScreeningConnectionResolver.validModel(model)) {
            throw new ValidationException("The model ID is not valid", AiCredentialRules.MODEL_INVALID);
        }
        return model;
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private record Values(@Nullable String moderationKey, @Nullable String guardUrl, @Nullable String guardKey,
                          @Nullable String guardModel) {
        @Override
        public String toString() {
            return "Values[guardUrl=" + guardUrl + ", guardModel=" + guardModel + "]";
        }
    }
}
