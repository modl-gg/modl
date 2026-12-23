package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.connection.AiCredentialRules;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class ScreeningConnectionResolver {
    private static final Pattern MODEL_ID = Pattern.compile("[\\x21-\\x7E]{1,200}");

    private final CapabilityEnvironment environment;
    private final AiBaseUrlPolicy baseUrlPolicy;

    public ScreeningConnectionResolver(CapabilityEnvironment environment, AiBaseUrlPolicy baseUrlPolicy) {
        this.environment = environment;
        this.baseUrlPolicy = baseUrlPolicy;
    }

    public Managed managed() {
        return environment.managed();
    }

    public Optional<ScreeningKind> environmentKind() {
        return ScreeningKind.parse(environment.provider());
    }

    public ScreeningConnectionState resolve(ScreeningSettings stored) {
        if (environment.provider() == null) {
            if (environment.anySet()) {
                return new ScreeningConnectionState(Readiness.CONFIG_PROVIDER_MISSING, ScreeningKind.NONE, Optional.empty(), managed());
            }
            return effective(stored.effectiveKind(), stored);
        }
        return environmentKind()
            .map(kind -> effective(kind, stored))
            .orElseGet(() -> new ScreeningConnectionState(Readiness.CONFIG_PROVIDER_UNKNOWN, ScreeningKind.NONE, Optional.empty(),
                managed()));
    }

    public ScreeningConnectionState effective(ScreeningKind kind, ScreeningSettings stored) {
        boolean managedKind = environmentKind().filter(kind::equals).isPresent();
        Managed managed = managedKind ? environment.managed() : Managed.NONE;
        return switch (kind) {
            case NONE -> new ScreeningConnectionState(Readiness.NOT_CONFIGURED, kind, Optional.empty(), managed);
            case MODERATION_API -> moderation(stored, managedKind, managed);
            case GUARD_MODEL -> guard(stored, managedKind, managed);
        };
    }

    public static boolean validModel(@Nullable String model) {
        return model != null && MODEL_ID.matcher(model).matches();
    }

    private ScreeningConnectionState moderation(ScreeningSettings stored, boolean managedKind, Managed managed) {
        URI baseUrl = managedKind && environment.baseUrl() != null
            ? baseUrlPolicy.check(environment.baseUrl()).validUrl().orElse(null)
            : ScreeningCatalog.MODERATION_BASE_URL;
        if (baseUrl == null) {
            return new ScreeningConnectionState(Readiness.BASE_URL_INVALID, ScreeningKind.MODERATION_API, Optional.empty(), managed);
        }
        String key = managedKind ? environment.apiKey() : stored.moderationApiKey();
        String model = managedKind && environment.model() != null ? environment.model() : ScreeningCatalog.MODERATION_MODEL;
        ScreeningConnection connection = new ScreeningConnection(ScreeningKind.MODERATION_API, baseUrl, key, model);
        Readiness readiness = AiCredentialRules.validKey(key) ? Readiness.READY : Readiness.KEY_MISSING;
        return new ScreeningConnectionState(readiness, ScreeningKind.MODERATION_API, Optional.of(connection), managed);
    }

    private ScreeningConnectionState guard(ScreeningSettings stored, boolean managedKind, Managed managed) {
        String rawUrl = managedKind ? environment.baseUrl() : stored.guardBaseUrl();
        URI baseUrl = rawUrl == null ? null : baseUrlPolicy.check(rawUrl).validUrl().orElse(null);
        if (baseUrl == null) {
            return new ScreeningConnectionState(Readiness.BASE_URL_INVALID, ScreeningKind.GUARD_MODEL, Optional.empty(), managed);
        }
        String key = managedKind ? environment.apiKey() : stored.guardKey();
        String model = managedKind && environment.model() != null ? environment.model() : stored.guardModel();
        ScreeningConnection connection = new ScreeningConnection(ScreeningKind.GUARD_MODEL, baseUrl, key, model);
        Readiness readiness = key != null && !AiCredentialRules.validKey(key) ? Readiness.KEY_MISSING
            : validModel(model) ? Readiness.READY : Readiness.MODEL_MISSING;
        return new ScreeningConnectionState(readiness, ScreeningKind.GUARD_MODEL, Optional.of(connection), managed);
    }
}
