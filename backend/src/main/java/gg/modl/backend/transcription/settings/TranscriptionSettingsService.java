package gg.modl.backend.transcription.settings;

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
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.service.SettingsWrite;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class TranscriptionSettingsService {
    public static final String PROVIDER_UNKNOWN = "TRANSCRIPTION_PROVIDER_UNKNOWN";
    public static final String NOT_READY = "TRANSCRIPTION_NOT_READY";
    public static final String MANAGED_BY_CONFIG = "TRANSCRIPTION_MANAGED_BY_CONFIG";
    public static final String LIMITS_INVALID = "TRANSCRIPTION_LIMITS_INVALID";
    static final Set<AcknowledgementKind> ACCEPTED_ACKNOWLEDGEMENTS = EnumSet.of(AcknowledgementKind.PROVIDER_TRAINING,
        AcknowledgementKind.REPORT_TRANSCRIPTION, AcknowledgementKind.LIVE_TRANSCRIPTION);
    private static final String LIMITS_CHANGED = "The transcription limits were changed by another user. Reload and retry.";

    private final TranscriptionSettingsStore store;
    private final TranscriptionProviderCatalog catalog;
    private final AiBaseUrlPolicy baseUrlPolicy;
    private final TranscriptionConnectionResolver resolver;
    private final UnitOfWork unitOfWork;
    private final PanelActionAuditor auditor;
    private final AuditActors auditActors;
    private final InstanceContext instance;
    private final AiConnectScopes scopes;
    private final List<TranscriptionSettingsListener> listeners;
    private final Clock clock;

    public TranscriptionSettingsService(TranscriptionSettingsStore store, TranscriptionProviderCatalog catalog,
                                        AiBaseUrlPolicy baseUrlPolicy, CapabilityEnvironmentReader environment, UnitOfWork unitOfWork,
                                        PanelActionAuditor auditor, AuditActors auditActors, InstanceContext instance,
                                        AiConnectScopes scopes, List<TranscriptionSettingsListener> listeners, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.baseUrlPolicy = baseUrlPolicy;
        this.resolver = new TranscriptionConnectionResolver(environment.read(AiCapability.TRANSCRIPTION), catalog, baseUrlPolicy);
        this.unitOfWork = unitOfWork;
        this.auditor = auditor;
        this.auditActors = auditActors;
        this.instance = instance;
        this.scopes = scopes;
        this.listeners = List.copyOf(listeners);
        this.clock = clock;
    }

    public TranscriptionConnectionState state() {
        return resolver.resolve(store.current());
    }

    public Optional<TranscriptionConnection> usable() {
        TranscriptionSettings stored = store.current();
        return resolver.resolve(stored).ready().filter(connection -> !connection.provider().capabilities().trainsOnDataByDefault()
            || stored.effectiveAcknowledgements().holds(AcknowledgementKind.PROVIDER_TRAINING));
    }

    public TranscriptionSettings settings() {
        return store.current();
    }

    public TranscriptionSettingsView view() {
        TranscriptionSettings stored = store.current();
        TranscriptionConnectionState state = resolver.resolve(stored);
        String environmentProvider = resolver.environmentProvider();
        List<TranscriptionSettingsView.ConnectionInfo> connections = new ArrayList<>();
        for (TranscriptionProviderDefinition provider : catalog.all()) {
            if (stored.connection(provider.id()).isPresent() || provider.id().equals(environmentProvider)) {
                resolver.effective(provider, stored).connection().ifPresent(connection -> connections.add(info(connection, stored)));
            }
        }
        String active = environmentProvider != null ? environmentProvider
            : catalog.find(stored.activeProvider()).map(TranscriptionProviderDefinition::id).orElse(null);
        return new TranscriptionSettingsView(catalog.all(), active, connections, state.managed(), state.readiness(),
            stored.effectiveLimits(), stored.effectiveLiveLimits(), stored.effectivePrices(), stored.effectiveAcknowledgements(),
            stored.hintTerms(), stored.limitsVersion());
    }

    public TranscriptionSettingsView saveConnection(String actorEmail, String providerId, TranscriptionConnectionInput input) {
        TranscriptionProviderDefinition provider = provider(providerId);
        String givenBaseUrl = blankToNull(input.baseUrl());
        requireWritable(provider, givenBaseUrl != null, input.apiKey() != null, input.model() != null);
        String baseUrl = givenBaseUrl == null ? null : providerUrl(provider, givenBaseUrl).toString();
        String apiKey = input.apiKey() == null ? null : validatedKey(input.apiKey().trim());
        String model = input.model() == null ? null : validatedModel(provider, input.model().trim());
        List<String> languages = TranscriptionCredentialRules.languages(input.languages());
        mutate(actorEmail, current -> {
            TranscriptionSettings saved = withSavedConnection(current, provider, baseUrl, apiKey, model, languages);
            return input.activate() ? activated(saved, provider) : saved;
        }, change -> change.describeConnection(provider));
        return view();
    }

    public TranscriptionSettingsView deleteConnection(String actorEmail, String providerId) {
        TranscriptionProviderDefinition provider = provider(providerId);
        requireNoConfiguredProvider();
        mutate(actorEmail, current -> current.withoutConnection(provider.id()), change -> change.removed(provider.id())
            ? Optional.of("Removed the " + provider.displayName() + " transcription connection")
            : Optional.empty());
        return view();
    }

    public TranscriptionSettingsView updateSettings(String actorEmail, TranscriptionSettingsUpdate update) {
        Optional<TranscriptionProviderDefinition> activating = Optional.ofNullable(blankToNull(update.activeProvider()))
            .map(this::provider);
        if (update.activeProvider() != null) {
            requireNoConfiguredProvider();
        }
        TranscriptionLimitsWrite limits = update.limits();
        if (limits != null && (!limits.limits().withinBounds() || !limits.liveLimits().withinBounds() || !limits.prices().valid())) {
            throw new ValidationException("The transcription limits are outside their allowed ranges", LIMITS_INVALID);
        }
        List<String> hintTerms = update.hintTerms() == null ? null : TranscriptionHintTerms.validated(update.hintTerms());
        String acknowledgedBy = auditActors.account(instance.instance(), actorEmail).displayName();
        Instant now = clock.instant();
        mutate(actorEmail, current -> {
            TranscriptionSettings next = current.withAcknowledgements(current.effectiveAcknowledgements()
                .with(update.acknowledgements(), ACCEPTED_ACKNOWLEDGEMENTS, acknowledgedBy, now));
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

    public TranscriptionConnection draft(TranscriptionDraft draft, boolean requireModel) {
        TranscriptionProviderDefinition provider = provider(draft.provider());
        TranscriptionSettings stored = store.current();
        Optional<TranscriptionConnection> base = resolver.effective(provider, stored).connection();
        String draftBaseUrl = blankToNull(draft.baseUrl());
        String draftApiKey = blankToNull(draft.apiKey());
        String draftModel = blankToNull(draft.model());
        URI baseUrl = draftBaseUrl != null
            ? draftUrl(provider, draftBaseUrl, base)
            : base.map(TranscriptionConnection::baseUrl).or(provider::baseUrl)
                .orElseThrow(() -> new ValidationException("Enter a base URL", AiBaseUrlPolicy.INVALID));
        String apiKey = draftApiKey != null
            ? validatedKey(draftApiKey.trim())
            : base.filter(connection -> connection.baseUrl().equals(baseUrl)).map(TranscriptionConnection::apiKey).orElse(null);
        String model = draftModel != null ? validatedModel(provider, draftModel.trim())
            : base.map(TranscriptionConnection::model).orElse(null);
        List<String> languages = TranscriptionCredentialRules.languages(draft.languages());
        if ((provider.requiresKey() && apiKey == null) || (requireModel && model == null)) {
            throw new ValidationException("Add the required key and choose a model first", NOT_READY);
        }
        return new TranscriptionConnection(provider, baseUrl, apiKey, model, languages);
    }

    public void recordVerified(TranscriptionConnection used, @Nullable AiResolvedScope scope) {
        long now = clock.millis();
        store.update(current -> {
            Optional<TranscriptionConnection> effective = resolver.effective(used.provider(), current).connection();
            if (effective.isEmpty() || !effective.get().fingerprint().equals(used.fingerprint())) {
                return current;
            }
            StoredTranscriptionConnection saved = current.connection(used.provider().id()).orElse(StoredTranscriptionConnection.EMPTY);
            return current.withConnection(used.provider().id(), saved.verified(now, scope));
        });
    }

    private TranscriptionSettings withSavedConnection(TranscriptionSettings current, TranscriptionProviderDefinition provider,
                                                      @Nullable String baseUrl, @Nullable String apiKey, @Nullable String model,
                                                      List<String> languages) {
        StoredTranscriptionConnection saved = current.connection(provider.id()).orElse(StoredTranscriptionConnection.EMPTY);
        String url = baseUrl != null ? baseUrl : saved.baseUrl() != null ? saved.baseUrl()
            : provider.baseUrl().map(URI::toString).orElse(null);
        String key = apiKey == null ? (Objects.equals(saved.baseUrl(), url) ? saved.apiKey() : null) : blankToNull(apiKey);
        String chosenModel = model == null ? saved.model() : blankToNull(model);
        return current.withConnection(provider.id(), saved.withValues(url, key, chosenModel, languages));
    }

    private static TranscriptionSettings withLimits(TranscriptionSettings current, TranscriptionLimitsWrite update) {
        if (current.limitsVersion() != update.expectedVersion()) {
            throw new StaleClientVersionException(LIMITS_CHANGED, current.limitsVersion());
        }
        return current.withLimits(update.limits(), update.liveLimits(), update.prices());
    }

    private TranscriptionSettings activated(TranscriptionSettings settings, TranscriptionProviderDefinition provider) {
        TranscriptionSettings next = resolver.environmentProvider() == null ? settings.withActiveProvider(provider.id()) : settings;
        TranscriptionConnectionState state = resolver.resolve(next);
        if (state.ready().isEmpty() || state.provider() == null || !state.provider().id().equals(provider.id())) {
            throw new ValidationException("Add the required key and choose a model first", NOT_READY);
        }
        if (provider.capabilities().trainsOnDataByDefault()) {
            next.effectiveAcknowledgements().require(AcknowledgementKind.PROVIDER_TRAINING);
        }
        return next;
    }

    private void mutate(String actorEmail, UnaryOperator<TranscriptionSettings> change,
                        Function<TranscriptionSettingsChange, Optional<String>> audit) {
        unitOfWork.write(() -> {
            SettingsWrite<TranscriptionSettings> write = store.change(change);
            audit.apply(new TranscriptionSettingsChange(write.before(), write.after().data()))
                .ifPresent(description -> auditor.recordStaffAction(instance.instance(), actorEmail, description));
            unitOfWork.afterCommit(() -> listeners.forEach(TranscriptionSettingsListener::transcriptionSettingsChanged));
        });
    }

    private void requireWritable(TranscriptionProviderDefinition provider, boolean baseUrl, boolean apiKey, boolean model) {
        Managed managed = resolver.managed();
        String environmentProvider = resolver.environmentProvider();
        if (environmentProvider == null) {
            if (managed.any()) {
                throw managedByConfig();
            }
            return;
        }
        if (!environmentProvider.equals(provider.id()) || (baseUrl && managed.baseUrl()) || (apiKey && managed.apiKey())
            || (model && managed.model())) {
            throw managedByConfig();
        }
    }

    private void requireNoConfiguredProvider() {
        if (resolver.managed().any()) {
            throw managedByConfig();
        }
    }

    private TranscriptionProviderDefinition provider(String providerId) {
        return catalog.find(providerId)
            .orElseThrow(() -> new ValidationException("This transcription provider is not supported", PROVIDER_UNKNOWN));
    }

    private URI draftUrl(TranscriptionProviderDefinition provider, String raw, Optional<TranscriptionConnection> base) {
        URI url = baseUrlPolicy.require(raw.trim());
        return base.map(TranscriptionConnection::baseUrl).filter(url::equals).orElseGet(() -> providerUrl(provider, raw));
    }

    private URI providerUrl(TranscriptionProviderDefinition provider, String raw) {
        URI url = baseUrlPolicy.require(raw.trim());
        if (!provider.editableBaseUrl() && !provider.offers(url)) {
            throw new ValidationException("This provider accepts only its listed endpoints", AiBaseUrlPolicy.INVALID);
        }
        return url;
    }

    private static String validatedKey(String key) {
        if (!key.isEmpty() && !TranscriptionCredentialRules.validKey(key)) {
            throw new ValidationException("The API key contains characters that are not allowed", AiCredentialRules.KEY_INVALID);
        }
        return key;
    }

    private static String validatedModel(TranscriptionProviderDefinition provider, String model) {
        if (!model.isEmpty() && !TranscriptionCredentialRules.validModel(provider, model)) {
            throw new ValidationException("The model ID is not valid", AiCredentialRules.MODEL_INVALID);
        }
        return model;
    }

    private TranscriptionSettingsView.ConnectionInfo info(TranscriptionConnection connection, TranscriptionSettings stored) {
        StoredTranscriptionConnection saved = stored.connection(connection.provider().id()).orElse(StoredTranscriptionConnection.EMPTY);
        boolean sameUrl = Objects.equals(saved.baseUrl(), connection.baseUrl().toString());
        AiResolvedScope scope = scopes.latest(connection.baseUrl()).orElse(sameUrl ? saved.resolvedScope() : null);
        Instant verifiedAt = sameUrl && saved.verifiedAt() != null ? Instant.ofEpochMilli(saved.verifiedAt()) : null;
        return new TranscriptionSettingsView.ConnectionInfo(connection.provider().id(), connection.baseUrl().toString(),
            connection.apiKey() != null, connection.model(), connection.languages(), verifiedAt, scope);
    }

    private static ConflictException managedByConfig() {
        return new ConflictException("This setting is managed by the server configuration", MANAGED_BY_CONFIG);
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
