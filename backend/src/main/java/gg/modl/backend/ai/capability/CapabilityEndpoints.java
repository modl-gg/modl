package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.connection.AiCredentialRules;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import java.net.URI;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public final class CapabilityEndpoints<P extends CapabilityProvider> {
    private final AiCapability capability;
    private final CapabilityEnvironment environment;
    private final CapabilityCatalog<P> catalog;
    private final AiBaseUrlPolicy baseUrlPolicy;
    private final Optional<P> environmentMatch;

    public CapabilityEndpoints(AiCapability capability, CapabilityEnvironment environment, CapabilityCatalog<P> catalog,
                               AiBaseUrlPolicy baseUrlPolicy) {
        this.capability = capability;
        this.environment = environment;
        this.catalog = catalog;
        this.baseUrlPolicy = baseUrlPolicy;
        this.environmentMatch = catalog.find(environment.provider());
    }

    public Managed managed() {
        return environment.managed();
    }

    @Nullable
    public String environmentProvider() {
        return environmentMatch.map(CapabilityProvider::id).orElse(environment.provider());
    }

    public boolean manages(P provider) {
        return environmentMatch.map(CapabilityProvider::id).filter(provider.id()::equals).isPresent();
    }

    public EndpointResolution<P> resolve(@Nullable String activeProvider, Function<String, Optional<? extends StoredEndpoint>> stored) {
        String configured = environment.provider();
        if (configured == null) {
            if (environment.anySet()) {
                return failed(Readiness.CONFIG_PROVIDER_MISSING);
            }
            return catalog.find(activeProvider)
                .map(provider -> effective(provider, stored.apply(provider.id())))
                .orElseGet(() -> failed(Readiness.NOT_CONFIGURED));
        }
        return environmentMatch
            .map(provider -> effective(provider, stored.apply(provider.id())))
            .orElseGet(() -> failed(Readiness.CONFIG_PROVIDER_UNKNOWN));
    }

    public EndpointResolution<P> effective(P provider, Optional<? extends StoredEndpoint> stored) {
        boolean managedProvider = manages(provider);
        Managed managed = managedProvider ? environment.managed() : Managed.NONE;
        StoredEndpoint saved = orNone(stored);
        URI baseUrl = managed.baseUrl() ? environmentUrl(provider) : storedUrl(provider, saved);
        if (baseUrl == null) {
            return new EndpointResolution<>(Readiness.BASE_URL_INVALID, provider, Optional.empty(), managed);
        }
        String environmentKey = environment.apiKey();
        String apiKey = managed.apiKey() && environmentKey != null ? environmentKey : keyBoundTo(saved, baseUrl);
        String model = managedProvider && environment.model() != null ? environment.model()
            : provider.presetModel().orElse(saved.model());
        CapabilityEndpoint<P> endpoint = new CapabilityEndpoint<>(provider, baseUrl, apiKey, model);
        return new EndpointResolution<>(readiness(endpoint), provider, Optional.of(endpoint), managed);
    }

    public CapabilityEndpoint<P> draft(P provider, Optional<? extends StoredEndpoint> stored, EndpointInput draft, boolean requireModel) {
        Optional<CapabilityEndpoint<P>> base = effective(provider, stored).endpoint();
        String draftUrl = blankToNull(draft.baseUrl());
        String draftKey = blankToNull(draft.apiKey());
        String draftModel = blankToNull(draft.model());
        URI baseUrl = draftUrl != null
            ? draftUrl(provider, draftUrl, base)
            : base.map(CapabilityEndpoint::baseUrl).or(provider::defaultBaseUrl)
                .orElseThrow(() -> new ValidationException("Enter a base URL", AiBaseUrlPolicy.INVALID));
        String apiKey = draftKey != null
            ? validatedKey(draftKey.trim())
            : base.filter(endpoint -> endpoint.baseUrl().equals(baseUrl)).map(CapabilityEndpoint::apiKey).orElse(null);
        String model = draftModel != null
            ? validatedModel(provider, draftModel.trim())
            : base.map(CapabilityEndpoint::model).orElse(null);
        if ((provider.requiresKey() && apiKey == null) || (requireModel && model == null)) {
            throw notReady();
        }
        return new CapabilityEndpoint<>(provider, baseUrl, apiKey, model);
    }

    public EndpointValues saved(P provider, Optional<? extends StoredEndpoint> stored, EndpointInput input) {
        requireWritable(provider, input);
        StoredEndpoint saved = orNone(stored);
        String givenUrl = blankToNull(input.baseUrl());
        boolean newKey = blankToNull(input.apiKey()) != null;
        String url = givenUrl != null ? providerUrl(provider, givenUrl).toString()
            : (newKey ? effective(provider, stored).endpoint().map(endpoint -> endpoint.baseUrl().toString()) : Optional.<String>empty())
                .or(() -> Optional.ofNullable(saved.baseUrl()))
                .or(() -> provider.defaultBaseUrl().map(URI::toString))
                .orElse(null);
        String apiKey = input.apiKey() == null
            ? Objects.equals(saved.baseUrl(), url) ? saved.apiKey() : null
            : blankToNull(validatedKey(input.apiKey().trim()));
        String model = input.model() == null || provider.presetModel().isPresent()
            ? saved.model()
            : blankToNull(validatedModel(provider, input.model().trim()));
        return new EndpointValues(url, apiKey, model);
    }

    public void requireUnmanaged() {
        if (environment.managed().any()) {
            throw managedByConfig();
        }
    }

    public P provider(String id) {
        return catalog.find(id).orElseThrow(() -> new ValidationException("This " + capability.noun() + " provider is not supported",
            capability.providerUnknownCode()));
    }

    public String validatedModel(P provider, String model) {
        if (!model.isEmpty() && !catalog.acceptsModel(provider, model)) {
            throw new ValidationException("The model ID is not valid", AiCredentialRules.MODEL_INVALID);
        }
        return model;
    }

    public ValidationException notReady() {
        return new ValidationException("Add the required key and choose a model first", capability.notReadyCode());
    }

    private void requireWritable(P provider, EndpointInput input) {
        Managed managed = environment.managed();
        if (environment.provider() == null) {
            if (managed.any()) {
                throw managedByConfig();
            }
            return;
        }
        if (!manages(provider) || (input.baseUrl() != null && managed.baseUrl()) || (input.apiKey() != null && managed.apiKey())
            || (input.model() != null && managed.model())) {
            throw managedByConfig();
        }
    }

    @Nullable
    private URI environmentUrl(P provider) {
        String configured = environment.baseUrl();
        if (configured != null) {
            return baseUrlPolicy.check(configured).validUrl().orElse(null);
        }
        return provider.defaultBaseUrl().orElse(null);
    }

    @Nullable
    private URI storedUrl(P provider, StoredEndpoint saved) {
        String stored = saved.baseUrl();
        if (stored != null) {
            return baseUrlPolicy.check(stored).validUrl()
                .filter(url -> provider.editableBaseUrl() || provider.offers(url))
                .orElse(null);
        }
        return provider.defaultBaseUrl().orElse(null);
    }

    private Readiness readiness(CapabilityEndpoint<P> endpoint) {
        String apiKey = endpoint.apiKey();
        if (endpoint.provider().requiresKey() && apiKey == null) {
            return Readiness.KEY_MISSING;
        }
        if (apiKey != null && !AiCredentialRules.validKey(apiKey)) {
            return Readiness.KEY_MISSING;
        }
        String model = endpoint.model();
        if (model == null || !catalog.acceptsModel(endpoint.provider(), model)) {
            return Readiness.MODEL_MISSING;
        }
        return Readiness.READY;
    }

    private URI draftUrl(P provider, String raw, Optional<CapabilityEndpoint<P>> base) {
        URI url = baseUrlPolicy.require(raw.trim());
        return base.map(CapabilityEndpoint::baseUrl).filter(url::equals).orElseGet(() -> providerUrl(provider, raw));
    }

    private URI providerUrl(P provider, String raw) {
        URI url = baseUrlPolicy.require(raw.trim());
        if (!provider.editableBaseUrl() && !provider.offers(url)) {
            throw new ValidationException("This provider accepts only its listed endpoints", AiBaseUrlPolicy.INVALID);
        }
        return url;
    }

    private static String validatedKey(String key) {
        if (!key.isEmpty() && !AiCredentialRules.validKey(key)) {
            throw new ValidationException("The API key contains characters that are not allowed", AiCredentialRules.KEY_INVALID);
        }
        return key;
    }

    @Nullable
    private static String keyBoundTo(StoredEndpoint saved, URI baseUrl) {
        return saved.apiKey() != null && Objects.equals(saved.baseUrl(), baseUrl.toString()) ? saved.apiKey() : null;
    }

    private static StoredEndpoint orNone(Optional<? extends StoredEndpoint> stored) {
        return stored.<StoredEndpoint>map(Function.identity()).orElse(StoredEndpoint.NONE);
    }

    private EndpointResolution<P> failed(Readiness readiness) {
        return new EndpointResolution<>(readiness, null, Optional.empty(), environment.managed());
    }

    private ConflictException managedByConfig() {
        return new ConflictException("This setting is managed by the server configuration", capability.managedByConfigCode());
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
