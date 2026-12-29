package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEndpoint;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilityScopes;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.EndpointInput;
import gg.modl.backend.ai.capability.EndpointResolution;
import gg.modl.backend.ai.capability.EndpointValues;
import gg.modl.backend.ai.capability.EndpointVerification;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.settings.acknowledgement.AcceptedAcknowledgements;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.screening.settings.ScreeningSettings.StoredScreeningConnection;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class ScreeningSettingsService {
    public static final String NOT_READY = AiCapability.SCREENING.notReadyCode();
    public static final String MANAGED_BY_CONFIG = AiCapability.SCREENING.managedByConfigCode();
    public static final String LIMITS_INVALID = "SCREENING_LIMITS_INVALID";
    static final EnumSet<AcknowledgementKind> ACCEPTED_ACKNOWLEDGEMENTS = EnumSet.of(AcknowledgementKind.PUBLIC_SCREENING);
    private static final String LIMITS_CHANGED = "The screening limits were changed by another user. Reload and retry.";

    private final ScreeningSettingsStore store;
    private final CapabilityEndpoints<ScreeningProvider> endpoints;
    private final CapabilitySettingsWrites writes;
    private final AuditActors auditActors;
    private final InstanceContext instance;
    private final CapabilityScopes scopes;
    private final List<ScreeningSettingsListener> listeners;
    private final Clock clock;

    public ScreeningSettingsService(ScreeningSettingsStore store, ScreeningCatalog catalog, AiBaseUrlPolicy baseUrlPolicy,
                                    CapabilityEnvironmentReader environment, CapabilitySettingsWrites writes, AuditActors auditActors,
                                    InstanceContext instance, AiScopeResolver scopes, List<ScreeningSettingsListener> listeners,
                                    Clock clock) {
        this.store = store;
        this.endpoints = new CapabilityEndpoints<>(AiCapability.SCREENING, environment.read(AiCapability.SCREENING), catalog,
            baseUrlPolicy);
        this.writes = writes;
        this.auditActors = auditActors;
        this.instance = instance;
        this.scopes = new CapabilityScopes(scopes);
        this.listeners = List.copyOf(listeners);
        this.clock = clock;
    }

    public ScreeningConnectionState state() {
        return ScreeningConnectionState.of(resolve(store.current()));
    }

    public ScreeningSettings settings() {
        return store.current();
    }

    public ScreeningSettingsView view() {
        ScreeningSettings stored = store.current();
        EndpointResolution<ScreeningProvider> resolution = resolve(stored);
        ScreeningConnectionState state = ScreeningConnectionState.of(resolution);
        Optional<CapabilityEndpoint<ScreeningProvider>> endpoint = resolution.endpoint();
        Instant verifiedAt = endpoint.flatMap(effective -> stored.verification(effective.provider().id())
            .flatMap(verification -> verification.verifiedFor(Optional.of(effective.fingerprint())))).orElse(null);
        AiResolvedScope scope = endpoint.map(effective -> scopes.shown(effective.baseUrl(), stored.scope(effective.provider().id())))
            .orElse(null);
        Optional<CapabilityEndpoint<ScreeningProvider>> guard = effectiveOf(ScreeningCatalog.GUARD_MODEL, stored);
        Optional<CapabilityEndpoint<ScreeningProvider>> moderation = effectiveOf(ScreeningCatalog.MODERATION_API, stored);
        return new ScreeningSettingsView(state.kind(),
            moderation.map(CapabilityEndpoint::apiKey).isPresent(),
            guard.map(CapabilityEndpoint::baseUrl).map(URI::toString).orElse(null),
            guard.map(CapabilityEndpoint::apiKey).isPresent(),
            guard.map(CapabilityEndpoint::model).orElse(null),
            verifiedAt, scope, state.managed(), state.readiness(), stored.effectiveLimits(), stored.limitsVersion(),
            stored.effectiveAcknowledgements(), ACCEPTED_ACKNOWLEDGEMENTS, ScreeningCatalog.categories(state.kind()));
    }

    public ScreeningSettingsView saveConnection(String actorEmail, ScreeningConnectionInput input,
                                                List<AcknowledgementInput> acknowledgements) {
        Optional<ScreeningProvider> chosen = ScreeningCatalog.of(input.kind());
        if (chosen.isEmpty()) {
            endpoints.requireUnmanaged();
            mutate(actorEmail, current -> current.withActiveProvider(null), ScreeningSettingsChange::describeConnection);
            return view();
        }
        ScreeningProvider provider = chosen.get();
        EndpointInput endpoint = input.endpoint();
        String acknowledgedBy = acknowledger(actorEmail, acknowledgements);
        Instant now = clock.instant();
        Optional<RecordedScope> scope = effectiveOf(provider, connected(store.current(), provider, endpoint))
            .flatMap(effective -> scopes.resolve(effective.baseUrl()));
        mutate(actorEmail, current -> {
            ScreeningSettings next = CapabilityScopes.withRecordedScope(connected(current, provider, endpoint), provider.id(), scope);
            if (endpoints.environmentProvider() == null) {
                next = next.withActiveProvider(provider.id());
            }
            EndpointResolution<ScreeningProvider> resolution = resolve(next);
            if (resolution.ready().filter(ready -> ready.provider().equals(provider)).isEmpty()) {
                throw endpoints.notReady();
            }
            return acknowledged(next, acknowledgements, acknowledgedBy, now);
        }, ScreeningSettingsChange::describeConnection);
        return view();
    }

    public ScreeningSettingsView deleteConnection(String actorEmail) {
        endpoints.requireUnmanaged();
        mutate(actorEmail, ScreeningSettings::withoutConnections, ScreeningSettingsChange::describeConnection);
        return view();
    }

    public ScreeningSettingsView updateSettings(String actorEmail, @Nullable ScreeningLimitsWrite limits,
                                                List<AcknowledgementInput> acknowledgements) {
        if (limits != null && !limits.limits().withinBounds()) {
            throw new ValidationException("The screening limits are outside their allowed ranges", LIMITS_INVALID);
        }
        String acknowledgedBy = acknowledger(actorEmail, acknowledgements);
        Instant now = clock.instant();
        mutate(actorEmail, current -> {
            ScreeningSettings next = acknowledged(current, acknowledgements, acknowledgedBy, now);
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

    public ScreeningConnection draft(ScreeningConnectionInput input, boolean requireModel) {
        ScreeningProvider provider = ScreeningCatalog.of(input.kind()).orElseThrow(endpoints::notReady);
        return ScreeningConnection.of(endpoints.draft(provider, store.current().connection(provider.id()), input.endpoint(),
            requireModel));
    }

    public boolean recordVerified(ScreeningConnection used, Optional<AiResolvedScope> scope) {
        long now = clock.millis();
        ScreeningSettings stored = store.update(current -> resolve(current).ready()
            .filter(effective -> effective.fingerprint().equals(used.fingerprint()))
            .map(effective -> CapabilityScopes.withConnectScope(current.withVerification(effective.provider().id(),
                new EndpointVerification(used.fingerprint(), now)), effective.provider().id(), effective.baseUrl(), scope))
            .orElse(current));
        return resolve(stored).fingerprint().filter(used.fingerprint()::equals).isPresent();
    }

    private ScreeningSettings connected(ScreeningSettings settings, ScreeningProvider provider, EndpointInput endpoint) {
        EndpointValues values = endpoints.saved(provider, settings.connection(provider.id()), endpoint);
        return settings.withConnection(provider.id(), new StoredScreeningConnection(values.baseUrl(), values.apiKey(), values.model()));
    }

    public static String screenedHost(URI baseUrl) {
        String host = baseUrl.getHost();
        return host == null ? "" : host.toLowerCase(Locale.ROOT);
    }

    private String acknowledger(String actorEmail, List<AcknowledgementInput> acknowledgements) {
        return acknowledgements.isEmpty() ? "" : auditActors.account(instance.instance(), actorEmail).displayName();
    }

    private ScreeningSettings acknowledged(ScreeningSettings settings, List<AcknowledgementInput> acknowledgements,
                                           String acknowledgedBy, Instant now) {
        return settings.withAcknowledgements(settings.effectiveAcknowledgements()
            .with(acknowledgements, accepted(settings), acknowledgedBy, now));
    }

    private AcceptedAcknowledgements accepted(ScreeningSettings current) {
        Optional<String> guardHost = effectiveOf(ScreeningCatalog.GUARD_MODEL, current).map(endpoint -> screenedHost(endpoint.baseUrl()));
        return AcceptedAcknowledgements.of(ACCEPTED_ACKNOWLEDGEMENTS)
            .withSubjects(AcknowledgementKind.PUBLIC_SCREENING, host -> guardHost.filter(host::equals).isPresent());
    }

    private EndpointResolution<ScreeningProvider> resolve(ScreeningSettings stored) {
        return endpoints.resolve(stored.activeProvider(), stored::connection);
    }

    private Optional<CapabilityEndpoint<ScreeningProvider>> effectiveOf(ScreeningProvider provider, ScreeningSettings stored) {
        if (stored.connection(provider.id()).isEmpty() && !endpoints.manages(provider)) {
            return Optional.empty();
        }
        return endpoints.effective(provider, stored.connection(provider.id())).endpoint();
    }

    private void mutate(String actorEmail, UnaryOperator<ScreeningSettings> change,
                        Function<ScreeningSettingsChange, Optional<String>> audit) {
        writes.write(store::change, actorEmail, change, (before, after) -> audit.apply(new ScreeningSettingsChange(before, after)),
            this::permittedUse, () -> listeners.forEach(ScreeningSettingsListener::screeningConnectionChanged));
    }

    private Optional<String> permittedUse(ScreeningSettings settings) {
        return resolve(settings).ready().map(endpoint -> String.join(":", endpoint.fingerprint(),
            String.valueOf(settings.effectiveAcknowledgements().holds(AcknowledgementKind.PUBLIC_SCREENING, screenedHost(endpoint.baseUrl()))),
            settings.scope(endpoint.provider().id()).flatMap(scope -> scope.forUrl(endpoint.baseUrl())).map(AiResolvedScope::name).orElse("")));
    }
}
