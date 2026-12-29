package gg.modl.backend.ai.connection;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironmentReader;
import gg.modl.backend.ai.capability.CapabilityScopes;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites;
import gg.modl.backend.ai.capability.CapabilitySettingsWrites.UseWatch;
import gg.modl.backend.ai.capability.EndpointInput;
import gg.modl.backend.ai.capability.EndpointValues;
import gg.modl.backend.ai.capability.RecordedScope;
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
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.TextValues;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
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
    private final ApplicationEventPublisher events;

    public AiConnectionService(CapabilityEnvironmentReader environment, AiSettingsStore store, AiProviderCatalog catalog,
                               AiBaseUrlPolicy baseUrlPolicy, AiShapeMemory shapeMemory, AiRuntime runtime, CapabilitySettingsWrites writes,
                               AiScopeResolver scopes, ApplicationEventPublisher events) {
        this.store = store;
        this.catalog = catalog;
        this.resolver = new AiConnectionResolver(environment.read(AiCapability.CHAT), catalog, baseUrlPolicy);
        this.endpoints = resolver.endpoints();
        this.shapeMemory = shapeMemory;
        this.runtime = runtime;
        this.writes = writes;
        this.scopes = new CapabilityScopes(scopes);
        this.events = events;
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
        requireValidPrices(input.livePrices());
        EndpointInput endpoint = new EndpointInput(input.baseUrl(), input.apiKey(), input.model());
        UnaryOperator<AiProviderSettings> connecting = current -> {
            EndpointValues values = endpoints.saved(provider, current.connection(provider.id()), endpoint);
            return withLive(withSavedConnection(current, provider, values), provider, input, liveModel);
        };
        Optional<RecordedScope> scope = resolver.effective(provider, connecting.apply(store.current())).connection()
            .flatMap(connection -> scopes.resolve(connection.baseUrl()));
        mutate(actorEmail, current -> {
            AiProviderSettings saved = CapabilityScopes.withRecordedScope(connecting.apply(current), provider.id(), scope);
            return input.activate() ? activated(saved, provider) : saved;
        }, change -> change.describeConnection(provider));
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
        Optional<AiProviderDefinition> activating = Optional.ofNullable(TextValues.blankToNull(activeProvider)).map(endpoints::provider);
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
        store.update(current -> shaped(current, used, shape, verifiedAt));
    }

    public void recordVerified(AiConnection used, AiRequestShape shape, Instant verifiedAt, Optional<AiResolvedScope> scope) {
        writes.writeUnaudited(store::change, current -> {
            if (effectiveIn(current, used).isEmpty()) {
                return current;
            }
            return CapabilityScopes.withConnectScope(shaped(current, used, shape, verifiedAt), used.provider().id(), used.baseUrl(),
                scope);
        }, List.of(liveUseWatch()));
    }

    private AiProviderSettings shaped(AiProviderSettings current, AiConnection used, AiRequestShape shape, @Nullable Instant verifiedAt) {
        Optional<AiConnection> effective = effectiveIn(current, used);
        if (effective.isEmpty() || (shape.equals(effective.get().shape()) && verifiedAt == null)) {
            return current;
        }
        String providerId = used.provider().id();
        StoredConnection saved = current.connection(providerId).orElse(StoredConnection.EMPTY);
        return current.withConnection(providerId,
            saved.withShape(shape, used.fingerprint(), verifiedAt == null ? null : verifiedAt.toEpochMilli()));
    }

    private Optional<AiConnection> effectiveIn(AiProviderSettings current, AiConnection used) {
        return resolver.resolve(current).connection().filter(effective -> effective.fingerprint().equals(used.fingerprint()));
    }

    private static AiProviderSettings withLive(AiProviderSettings current, AiProviderDefinition provider, AiConnectionInput input,
                                               @Nullable String liveModel) {
        if (input.liveModel() == null && input.livePrices() == null) {
            return current;
        }
        StoredConnection saved = current.connection(provider.id()).orElse(StoredConnection.EMPTY);
        return current.withConnection(provider.id(), saved.withLive(
            input.liveModel() == null ? saved.liveModel() : TextValues.blankToNull(liveModel),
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
            List.of(new UseWatch<>(settings -> resolver.resolve(settings).ready().map(AiConnection::fingerprint), runtime::reset),
                liveUseWatch()));
    }

    private UseWatch<AiProviderSettings> liveUseWatch() {
        return new UseWatch<>(this::liveUse, () -> events.publishEvent(new AiConnectionChanged()));
    }

    private Optional<String> liveUse(AiProviderSettings settings) {
        return resolver.resolve(settings).ready().map(connection -> {
            String providerId = connection.provider().id();
            return CapabilityDigest.of(providerId, connection.baseUrl().toString(), Objects.requireNonNullElse(connection.apiKey(), ""),
                settings.connection(providerId).map(StoredConnection::liveModel).orElse(""),
                settings.scope(providerId).flatMap(scope -> scope.forUrl(connection.baseUrl())).map(AiResolvedScope::name).orElse(""));
        });
    }

    private ConnectionInfo info(AiConnection connection, AiProviderSettings stored) {
        AiRequestShape shape = connection.shape();
        StoredConnection saved = stored.connection(connection.provider().id()).orElse(StoredConnection.EMPTY);
        Instant verifiedAt = shape == null || saved.verifiedAt() == null ? null : Instant.ofEpochMilli(saved.verifiedAt());
        URI baseUrl = connection.baseUrl();
        AiResolvedScope scope = scopes.shown(baseUrl, stored.scope(connection.provider().id()));
        return new ConnectionInfo(connection.provider().id(), baseUrl.toString(), connection.apiKey() != null,
            connection.model(), shape == null ? null : shape.outputMode(), verifiedAt, saved.liveModel(),
            saved.livePrices(), scope);
    }
}
