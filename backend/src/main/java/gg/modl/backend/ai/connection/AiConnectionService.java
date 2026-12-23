package gg.modl.backend.ai.connection;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilityScopes;
import gg.modl.backend.ai.capability.CapabilityScopes.ScopedEndpoint;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.EndpointInput;
import gg.modl.backend.ai.capability.EndpointValues;
import gg.modl.backend.ai.connection.AiProviderSettings.StoredConnection;
import gg.modl.backend.ai.connection.AiSettingsView.ConnectionInfo;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.model.AiRuntime;
import gg.modl.backend.ai.protocol.AiShapeMemory;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.database.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AiConnectionService implements AiConnections {
    public static final String PROVIDER_UNKNOWN = AiCapability.CHAT.providerUnknownCode();
    public static final String NOT_READY = AiCapability.CHAT.notReadyCode();
    public static final String MANAGED_BY_CONFIG = AiCapability.CHAT.managedByConfigCode();
    public static final String PRICE_INVALID = "AI_PRICE_INVALID";
    private static final String LIMITS_CHANGED = "The AI usage limits were changed by another user. Reload and retry.";

    private final AiSettingsStore store;
    private final AiProviderCatalog catalog;
    private final AiConnectionResolver resolver;
    private final CapabilityEndpoints<AiProviderDefinition> endpoints;
    private final AiShapeMemory shapeMemory;
    private final AiRuntime runtime;
    private final CapabilitySettingsWrites writes;
    private final CapabilityScopes scopes;

    public AiConnectionService(CapabilityEnvironmentReader environment, AiSettingsStore store, AiProviderCatalog catalog,
                               AiBaseUrlPolicy baseUrlPolicy, AiShapeMemory shapeMemory, AiRuntime runtime, CapabilitySettingsWrites writes,
                               AiScopeResolver scopes) {
        this.store = store;
        this.catalog = catalog;
        this.resolver = new AiConnectionResolver(environment.read(AiCapability.CHAT), catalog, baseUrlPolicy);
        this.endpoints = resolver.endpoints();
        this.shapeMemory = shapeMemory;
        this.runtime = runtime;
        this.writes = writes;
        this.scopes = new CapabilityScopes(scopes);
    }

    @Override
    public AiConnectionState state() {
        return resolver.resolve(store.current());
    }

    public AiStatusView status() {
        AiConnectionState state = state();
        return new AiStatusView(state.ready().isPresent(), state.readiness(),
            state.provider() == null ? null : state.provider().displayName(),
            state.connection().map(AiConnection::model).orElse(null));
    }

    public AiSettingsView view() {
        AiProviderSettings stored = store.current();
        AiConnectionState state = resolver.resolve(stored);
        String environmentProvider = endpoints.environmentProvider();
        String active = environmentProvider != null ? environmentProvider
            : catalog.find(stored.activeProvider()).map(AiProviderDefinition::id).orElse(null);
        List<ConnectionInfo> connections = new ArrayList<>();
        for (AiProviderDefinition provider : catalog.all()) {
            if (stored.connection(provider.id()).isPresent() || provider.id().equals(environmentProvider)) {
                resolver.effective(provider, stored).connection()
                    .ifPresent(connection -> connections.add(info(connection, stored)));
            }
        }
        return new AiSettingsView(catalog.all(), active, connections, state.managed(), state.readiness(), state.limits(),
            stored.limitsVersion());
    }

    public AiSettingsView saveConnection(String actorEmail, String providerId, AiConnectionInput input) {
        AiProviderDefinition provider = endpoints.provider(providerId);
        String liveModel = input.liveModel() == null ? null : endpoints.validatedModel(provider, input.liveModel().trim());
        requireValidPrices(input.prices());
        requireValidPrices(input.livePrices());
        EndpointInput endpoint = new EndpointInput(input.baseUrl(), input.apiKey(), input.model());
        mutate(actorEmail, current -> {
            EndpointValues values = endpoints.saved(provider, current.connection(provider.id()), endpoint);
            AiProviderSettings saved = withLive(withSavedConnection(current, provider, values), provider, input, liveModel);
            return input.activate() ? activated(saved, provider) : saved;
        }, change -> change.describeConnection(provider));
        recordScopeOf(provider);
        return view();
    }

    public AiSettingsView deleteConnection(String actorEmail, String providerId) {
        AiProviderDefinition provider = endpoints.provider(providerId);
        endpoints.requireUnmanaged();
        mutate(actorEmail, current -> current.withoutConnection(provider.id()), change -> change.removed(provider.id())
            ? Optional.of("Removed the " + provider.displayName() + " AI connection")
            : Optional.empty());
        return view();
    }

    public AiSettingsView updateSettings(String actorEmail, @Nullable String activeProvider, @Nullable AiLimitsWrite limitsUpdate) {
        Optional<AiProviderDefinition> activating = Optional.ofNullable(blankToNull(activeProvider)).map(endpoints::provider);
        if (activeProvider != null) {
            endpoints.requireUnmanaged();
        }
        mutate(actorEmail, current -> {
            AiProviderSettings next = limitsUpdate == null ? current : withLimits(current, limitsUpdate);
            if (activeProvider == null) {
                return next;
            }
            return activating.map(provider -> activated(next, provider)).orElseGet(() -> next.withActiveProvider(null));
        }, change -> change.describeSettings(activating.orElse(null)));
        return view();
    }

    public AiConnection draft(AiDraft draft, boolean requireModel) {
        AiProviderDefinition provider = endpoints.provider(draft.provider());
        return AiConnectionResolver.connectionOf(endpoints.draft(provider, store.current().connection(provider.id()),
            new EndpointInput(draft.baseUrl(), draft.apiKey(), draft.model()), requireModel));
    }

    public boolean isEffective(AiConnection connection) {
        return state().connection().map(AiConnection::fingerprint).filter(connection.fingerprint()::equals).isPresent();
    }

    @Override
    public void recordShape(AiConnection used, AiRequestShape shape, @Nullable Instant verifiedAt) {
        store.update(current -> {
            Optional<AiConnection> effective = resolver.resolve(current).connection();
            if (effective.isEmpty() || !effective.get().fingerprint().equals(used.fingerprint())
                || (shape.equals(effective.get().shape()) && verifiedAt == null)) {
                return current;
            }
            String providerId = used.provider().id();
            StoredConnection saved = current.connection(providerId).orElse(StoredConnection.EMPTY);
            return current.withConnection(providerId,
                saved.withShape(shape, used.fingerprint(), verifiedAt == null ? null : verifiedAt.toEpochMilli()));
        });
    }

    @Override
    public void recordResolvedScope(AiConnection used, AiResolvedScope scope) {
        String providerId = used.provider().id();
        store.update(current -> CapabilityScopes.withScope(current, current.connection(providerId), used.baseUrl(), scope,
            rescoped(providerId)));
    }

    private void recordScopeOf(AiProviderDefinition provider) {
        resolver.effective(provider, store.current()).connection().ifPresent(connection -> scopes.recordAfterSave(connection.baseUrl(),
            store::update, current -> current.connection(provider.id()), rescoped(provider.id())));
    }

    private static BiFunction<AiProviderSettings, ScopedEndpoint<StoredConnection>, AiProviderSettings> rescoped(String providerId) {
        return (current, scoped) -> current.withConnection(providerId, scoped.saved().withResolvedScope(scoped.scope()));
    }

    private static AiProviderSettings withLive(AiProviderSettings current, AiProviderDefinition provider, AiConnectionInput input,
                                               @Nullable String liveModel) {
        if (input.liveModel() == null && input.prices() == null && input.livePrices() == null) {
            return current;
        }
        StoredConnection saved = current.connection(provider.id()).orElse(StoredConnection.EMPTY);
        return current.withConnection(provider.id(), saved.withLive(
            input.liveModel() == null ? saved.liveModel() : blankToNull(liveModel),
            input.prices() == null ? saved.prices() : input.prices(),
            input.livePrices() == null ? saved.livePrices() : input.livePrices()));
    }

    private static void requireValidPrices(@Nullable AiTokenPrices prices) {
        if (prices != null && !prices.valid()) {
            throw new ValidationException("Enter prices between 0 and 1,000,000", PRICE_INVALID);
        }
    }

    private AiProviderSettings withSavedConnection(AiProviderSettings current, AiProviderDefinition provider, EndpointValues values) {
        StoredConnection saved = current.connection(provider.id()).orElse(StoredConnection.EMPTY);
        if (values.sameAs(saved)) {
            return current.withConnection(provider.id(), saved);
        }
        AiProviderSettings changed = current.withConnection(provider.id(),
            saved.withCredentials(values.baseUrl(), values.apiKey(), values.model()));
        return resolver.effective(provider, changed).connection()
            .flatMap(connection -> shapeMemory.recall(connection).map(verified -> changed.withConnection(provider.id(),
                changed.connection(provider.id()).orElseThrow()
                    .withShape(verified.shape(), connection.fingerprint(), verified.verifiedAt().toEpochMilli()))))
            .orElse(changed);
    }

    private static AiProviderSettings withLimits(AiProviderSettings current, AiLimitsWrite update) {
        if (current.limitsVersion() != update.expectedVersion()) {
            throw new StaleClientVersionException(LIMITS_CHANGED, current.limitsVersion());
        }
        return current.withLimits(update.limits());
    }

    private AiProviderSettings activated(AiProviderSettings settings, AiProviderDefinition provider) {
        AiProviderSettings next = endpoints.environmentProvider() == null ? settings.withActiveProvider(provider.id()) : settings;
        AiConnectionState state = resolver.resolve(next);
        if (state.ready().isEmpty() || state.provider() == null || !state.provider().id().equals(provider.id())) {
            throw endpoints.notReady();
        }
        return next;
    }

    private void mutate(String actorEmail, UnaryOperator<AiProviderSettings> change,
                        Function<AiSettingsChange, Optional<String>> audit) {
        writes.write(store::change, actorEmail, change, (before, after) -> audit.apply(new AiSettingsChange(before, after)),
            settings -> resolver.resolve(settings).ready().map(AiConnection::fingerprint), runtime::reset);
    }

    private ConnectionInfo info(AiConnection connection, AiProviderSettings stored) {
        AiRequestShape shape = connection.shape();
        StoredConnection saved = stored.connection(connection.provider().id()).orElse(StoredConnection.EMPTY);
        Instant verifiedAt = shape == null || saved.verifiedAt() == null ? null : Instant.ofEpochMilli(saved.verifiedAt());
        URI baseUrl = connection.baseUrl();
        AiResolvedScope scope = scopes.shown(baseUrl, stored.connection(connection.provider().id()));
        return new ConnectionInfo(connection.provider().id(), baseUrl.toString(), connection.apiKey() != null,
            connection.model(), shape == null ? null : shape.outputMode(), verifiedAt, saved.liveModel(), saved.prices(),
            saved.livePrices(), scope);
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
