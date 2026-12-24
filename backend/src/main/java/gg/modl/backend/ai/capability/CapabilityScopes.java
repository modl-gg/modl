package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import java.net.URI;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

public final class CapabilityScopes {
    private final AiScopeResolver resolver;

    public CapabilityScopes(AiScopeResolver resolver) {
        this.resolver = resolver;
    }

    @Nullable
    public AiResolvedScope shown(URI baseUrl, Optional<RecordedScope> recorded) {
        return resolver.known(baseUrl).or(() -> recorded.flatMap(scope -> scope.forUrl(baseUrl))).orElse(null);
    }

    public Optional<RecordedScope> resolve(URI baseUrl) {
        return resolver.resolve(baseUrl).map(scope -> RecordedScope.of(baseUrl, scope));
    }

    public <D extends ScopeRecords<D>> void recordAfterSave(String providerId, URI baseUrl, Consumer<UnaryOperator<D>> update) {
        resolver.resolve(baseUrl).ifPresent(scope -> update.accept(current -> withConnectScope(current, providerId, baseUrl,
            Optional.of(scope))));
    }

    public static <D extends ScopeRecords<D>> D withConnectScope(D current, String providerId, URI baseUrl,
                                                                 Optional<AiResolvedScope> scope) {
        return withRecordedScope(current, providerId, scope.map(resolved -> RecordedScope.of(baseUrl, resolved)));
    }

    public static <D extends ScopeRecords<D>> D withRecordedScope(D current, String providerId, Optional<RecordedScope> scope) {
        return scope
            .filter(recorded -> !current.scope(providerId).equals(Optional.of(recorded)))
            .map(recorded -> current.withScope(providerId, recorded))
            .orElse(current);
    }
}
