package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilityScopes;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.EndpointInput;
import gg.modl.backend.ai.capability.EndpointValues;
import gg.modl.backend.ai.capability.EndpointVerification;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.TextValues;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.settings.acknowledgement.AcceptedAcknowledgements;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettings.StoredTranscriptionConnection;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;

@Service
public class TranscriptionSettingsService {
    public static final String PROVIDER_UNKNOWN = AiCapability.TRANSCRIPTION.providerUnknownCode();
    public static final String NOT_READY = AiCapability.TRANSCRIPTION.notReadyCode();
    public static final String MANAGED_BY_CONFIG = AiCapability.TRANSCRIPTION.managedByConfigCode();
    public static final String LIMITS_INVALID = "TRANSCRIPTION_LIMITS_INVALID";
    static final EnumSet<AcknowledgementKind> ACCEPTED_ACKNOWLEDGEMENTS = EnumSet.of(AcknowledgementKind.PROVIDER_TRAINING,
        AcknowledgementKind.REPORT_TRANSCRIPTION, AcknowledgementKind.LIVE_TRANSCRIPTION);
    private static final String LIMITS_CHANGED = "The transcription limits were changed by another user. Reload and retry.";

    private final TranscriptionSettingsStore store;
    private final TranscriptionProviderCatalog catalog;
    private final TranscriptionConnectionResolver resolver;
    private final CapabilityEndpoints<TranscriptionProviderDefinition> endpoints;
    private final CapabilitySettingsWrites writes;
    private final AuditActors auditActors;
    private final InstanceContext instance;
    private final CapabilityScopes scopes;
    private final AcceptedAcknowledgements accepted;
    private final List<TranscriptionSettingsListener> listeners;
    private final Clock clock;

    public TranscriptionSettingsService(TranscriptionSettingsStore store, TranscriptionProviderCatalog catalog,
                                        AiBaseUrlPolicy baseUrlPolicy, CapabilityEnvironmentReader environment,
                                        CapabilitySettingsWrites writes, AuditActors auditActors, InstanceContext instance,
                                        AiScopeResolver scopes, List<TranscriptionSettingsListener> listeners, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.resolver = new TranscriptionConnectionResolver(environment.read(AiCapability.TRANSCRIPTION), catalog, baseUrlPolicy);
        this.endpoints = resolver.endpoints();
        this.writes = writes;
        this.auditActors = auditActors;
        this.instance = instance;
        this.scopes = new CapabilityScopes(scopes);
        this.accepted = AcceptedAcknowledgements.of(ACCEPTED_ACKNOWLEDGEMENTS).withSubjects(AcknowledgementKind.PROVIDER_TRAINING,
            providerId -> catalog.find(providerId).filter(provider -> provider.capabilities().trainsOnDataByDefault()).isPresent());
        this.listeners = List.copyOf(listeners);
        this.clock = clock;
    }

    public TranscriptionConnectionState state() {
        return resolver.resolve(store.current());
    }

    public Optional<TranscriptionConnection> usable() {
        TranscriptionSettings stored = store.current();
        return resolver.resolve(stored).ready().filter(connection -> trainingAcknowledged(stored, connection.provider()));
    }

    public TranscriptionSettings settings() {
        return store.current();
    }

    public TranscriptionSettingsView view() {
        TranscriptionSettings stored = store.current();
        TranscriptionConnectionState state = resolver.resolve(stored);
        String environmentProvider = endpoints.environmentProvider();
        String active = environmentProvider != null ? environmentProvider
            : catalog.find(stored.activeProvider()).map(TranscriptionProviderDefinition::id).orElse(null);
        List<TranscriptionSettingsView.ConnectionInfo> connections = new ArrayList<>();
        for (TranscriptionProviderDefinition provider : catalog.all()) {
            if (stored.connection(provider.id()).isPresent() || provider.id().equals(environmentProvider)) {
                resolver.effective(provider, stored).connection()
                    .ifPresent(connection -> connections.add(info(connection, stored)));
            }
        }
        return new TranscriptionSettingsView(catalog.all(), active, connections, state.managed(), state.readiness(),
            stored.effectiveLimits(), stored.effectiveLiveLimits(), stored.effectivePrices(), stored.effectiveAcknowledgements(),
            ACCEPTED_ACKNOWLEDGEMENTS, stored.hintTerms(), stored.limitsVersion());
    }

    public TranscriptionSettingsView saveConnection(String actorEmail, String providerId, TranscriptionConnectionInput input) {
        TranscriptionProviderDefinition provider = endpoints.provider(providerId);
        List<String> languages = TranscriptionCredentialRules.languages(input.languages());
        String acknowledgedBy = acknowledger(actorEmail, input.acknowledgements());
        Instant now = clock.instant();
        EndpointInput endpoint = input.endpoint();
        UnaryOperator<TranscriptionSettings> save = current -> {
            EndpointValues values = endpoints.saved(provider, current.connection(provider.id()), endpoint);
            StoredTranscriptionConnection saved = current.connection(provider.id()).orElse(StoredTranscriptionConnection.EMPTY);
            TranscriptionSettings next = acknowledged(current, input.acknowledgements(), acknowledgedBy, now)
                .withConnection(provider.id(), saved.withValues(values.baseUrl(), values.apiKey(), values.model(), languages));
            return input.activate() ? activated(next, provider) : next;
        };
        Optional<RecordedScope> scope = resolver.effective(provider, save.apply(store.current())).connection()
            .flatMap(connection -> scopes.resolve(connection.baseUrl()));
        mutate(actorEmail, current -> CapabilityScopes.withRecordedScope(save.apply(current), provider.id(), scope),
            change -> change.describeConnection(provider));
        return view();
    }

    public TranscriptionSettingsView deleteConnection(String actorEmail, String providerId) {
        TranscriptionProviderDefinition provider = endpoints.provider(providerId);
        endpoints.requireUnmanaged();
        mutate(actorEmail, current -> current.withoutConnection(provider.id()), change -> change.removed(provider.id())
            ? Optional.of("Removed the " + provider.displayName() + " transcription connection")
            : Optional.empty());
        return view();
    }

    public TranscriptionSettingsView updateSettings(String actorEmail, TranscriptionSettingsUpdate update) {
        Optional<TranscriptionProviderDefinition> activating = Optional.ofNullable(TextValues.blankToNull(update.activeProvider()))
            .map(endpoints::provider);
        if (update.activeProvider() != null) {
            endpoints.requireUnmanaged();
        }
        TranscriptionLimitsWrite limits = update.limits();
        if (limits != null && (!limits.limits().withinBounds() || !limits.liveLimits().withinBounds() || !limits.prices().valid())) {
            throw new ValidationException("The transcription limits are outside their allowed ranges", LIMITS_INVALID);
        }
        List<String> hintTerms = update.hintTerms() == null ? null : TranscriptionHintTerms.validated(update.hintTerms());
        String acknowledgedBy = acknowledger(actorEmail, update.acknowledgements());
        Instant now = clock.instant();
        mutate(actorEmail, current -> {
            TranscriptionSettings next = acknowledged(current, update.acknowledgements(), acknowledgedBy, now);
            if (limits != null) {
                next = withLimits(next, limits);
            }
            if (hintTerms != null) {
                next = next.withHintTerms(hintTerms);
            }
            if (update.activeProvider() == null) {
                return next;
            }
            TranscriptionSettings chosen = next;
            return activating.map(provider -> activated(chosen, provider)).orElseGet(() -> chosen.withActiveProvider(null));
        }, change -> change.describeSettings(activating.orElse(null)));
        return view();
    }

    public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
        if (inputs.isEmpty()) {
            return;
        }
        String acknowledgedBy = acknowledger(actorEmail, inputs);
        Instant now = clock.instant();
        mutate(actorEmail, current -> acknowledged(current, inputs, acknowledgedBy, now), change -> change.describeSettings(null));
    }

    public TranscriptionConnection draft(TranscriptionDraft draft, boolean requireModel) {
        TranscriptionProviderDefinition provider = endpoints.provider(draft.provider());
        return TranscriptionConnectionResolver.connectionOf(endpoints.draft(provider, store.current().connection(provider.id()),
            new EndpointInput(draft.baseUrl(), draft.apiKey(), draft.model()), requireModel),
            TranscriptionCredentialRules.languages(draft.languages()));
    }

    public boolean recordVerified(TranscriptionConnection used, boolean scored, Optional<AiResolvedScope> scope) {
        long now = clock.millis();
        String providerId = used.provider().id();
        TranscriptionSettings stored = store.update(current -> {
            Optional<TranscriptionConnection> effective = resolver.effective(used.provider(), current).connection();
            if (effective.isEmpty() || !effective.get().fingerprint().equals(used.fingerprint())) {
                return current;
            }
            return CapabilityScopes.withConnectScope(current.withVerification(providerId,
                new EndpointVerification(used.fingerprint(), now), scored), providerId, used.baseUrl(), scope);
        });
        return resolver.resolve(stored).ready().filter(active -> active.fingerprint().equals(used.fingerprint())).isPresent();
    }

    private static boolean trainingAcknowledged(TranscriptionSettings settings, TranscriptionProviderDefinition provider) {
        return !provider.capabilities().trainsOnDataByDefault()
            || settings.effectiveAcknowledgements().holds(AcknowledgementKind.PROVIDER_TRAINING, provider.id());
    }

    private String acknowledger(String actorEmail, List<AcknowledgementInput> inputs) {
        return inputs.isEmpty() ? "" : auditActors.account(instance.instance(), actorEmail).displayName();
    }

    private TranscriptionSettings acknowledged(TranscriptionSettings current, List<AcknowledgementInput> inputs,
                                                      String acknowledgedBy, Instant now) {
        if (inputs.isEmpty()) {
            return current;
        }
        return current.withAcknowledgements(current.effectiveAcknowledgements()
            .with(inputs, accepted, acknowledgedBy, now));
    }

    private static TranscriptionSettings withLimits(TranscriptionSettings current, TranscriptionLimitsWrite update) {
        if (current.limitsVersion() != update.expectedVersion()) {
            throw new StaleClientVersionException(LIMITS_CHANGED, current.limitsVersion());
        }
        return current.withLimits(update.limits(), update.liveLimits(), update.prices());
    }

    private TranscriptionSettings activated(TranscriptionSettings settings, TranscriptionProviderDefinition provider) {
        TranscriptionSettings next = endpoints.environmentProvider() == null ? settings.withActiveProvider(provider.id()) : settings;
        TranscriptionConnectionState state = resolver.resolve(next);
        if (state.ready().isEmpty() || state.provider() == null || !state.provider().id().equals(provider.id())) {
            throw endpoints.notReady();
        }
        if (provider.capabilities().trainsOnDataByDefault()) {
            next.effectiveAcknowledgements().require(AcknowledgementKind.PROVIDER_TRAINING, provider.id());
        }
        return next;
    }

    private void mutate(String actorEmail, UnaryOperator<TranscriptionSettings> change,
                        Function<TranscriptionSettingsChange, Optional<String>> audit) {
        writes.write(store::change, actorEmail, change, (before, after) -> audit.apply(new TranscriptionSettingsChange(before, after)),
            this::usableFingerprint, () -> listeners.forEach(TranscriptionSettingsListener::transcriptionConnectionChanged));
    }

    private Optional<String> usableFingerprint(TranscriptionSettings settings) {
        return resolver.resolve(settings).ready().filter(connection -> trainingAcknowledged(settings, connection.provider()))
            .map(TranscriptionConnection::fingerprint);
    }

    private TranscriptionSettingsView.ConnectionInfo info(TranscriptionConnection connection, TranscriptionSettings stored) {
        URI baseUrl = connection.baseUrl();
        AiResolvedScope scope = scopes.shown(baseUrl, stored.scope(connection.provider().id()));
        Instant verifiedAt = stored.verification(connection.provider().id())
            .flatMap(verification -> verification.verifiedFor(Optional.of(connection.fingerprint()))).orElse(null);
        return new TranscriptionSettingsView.ConnectionInfo(connection.provider().id(), baseUrl.toString(),
            connection.apiKey() != null, connection.model(), connection.languages(), verifiedAt, scope);
    }
}
