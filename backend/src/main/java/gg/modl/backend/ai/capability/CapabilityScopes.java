package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import java.net.URI;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

public final class CapabilityScopes {
    private final AiScopeResolver resolver;

    public CapabilityScopes(AiScopeResolver resolver) {
        this.resolver = resolver;
    }

    @Nullable
    public AiResolvedScope shown(URI baseUrl, Optional<? extends StoredEndpoint> saved) {
        return resolver.known(baseUrl).or(() -> recorded(saved, baseUrl)).orElse(null);
    }

    public <D, S extends StoredEndpoint> void recordAfterSave(URI baseUrl, Consumer<UnaryOperator<D>> update,
                                                              Function<D, Optional<S>> saved,
                                                              BiFunction<D, ScopedEndpoint<S>, D> write) {
        resolver.resolve(baseUrl).ifPresent(scope -> update.accept(current -> withScope(current, saved.apply(current), baseUrl, scope,
            write)));
    }

    public static <D, S extends StoredEndpoint> D withScope(D current, Optional<S> saved, URI baseUrl, AiResolvedScope scope,
                                                            BiFunction<D, ScopedEndpoint<S>, D> write) {
        return saved.filter(endpoint -> savedFor(endpoint, baseUrl) && endpoint.resolvedScope() != scope)
            .map(endpoint -> write.apply(current, new ScopedEndpoint<>(endpoint, scope)))
            .orElse(current);
    }

    private static Optional<AiResolvedScope> recorded(Optional<? extends StoredEndpoint> saved, URI baseUrl) {
        return saved.filter(endpoint -> savedFor(endpoint, baseUrl)).map(StoredEndpoint::resolvedScope);
    }

    private static boolean savedFor(StoredEndpoint endpoint, URI baseUrl) {
        return Objects.equals(endpoint.baseUrl(), baseUrl.toString());
    }

    public record ScopedEndpoint<S extends StoredEndpoint>(S saved, AiResolvedScope scope) {
    }
}
