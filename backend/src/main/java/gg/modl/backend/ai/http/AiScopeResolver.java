package gg.modl.backend.ai.http;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class AiScopeResolver {
    static final Duration LOOKUP_LIMIT = Duration.ofSeconds(2);
    private static final Executor LOOKUPS = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("modl-ai-scope").factory());

    private final AiConnectScopes scopes;
    private final AiDnsResolver.HostLookup lookup;

    @Autowired
    public AiScopeResolver(AiConnectScopes scopes) {
        this(scopes, AiDnsResolver.HostLookup.SYSTEM);
    }

    AiScopeResolver(AiConnectScopes scopes, AiDnsResolver.HostLookup lookup) {
        this.scopes = scopes;
        this.lookup = lookup;
    }

    public Optional<AiResolvedScope> known(URI target) {
        return scopes.latest(target);
    }

    public Optional<AiResolvedScope> resolve(URI target) {
        Optional<AiResolvedScope> known = scopes.latest(target);
        String host = target.getHost();
        if (known.isPresent() || host == null) {
            return known;
        }
        Optional<AiResolvedScope> resolved = lookup(unbracketed(host));
        resolved.ifPresent(scope -> scopes.record(target, scope));
        return resolved;
    }

    private Optional<AiResolvedScope> lookup(String host) {
        CompletableFuture<InetAddress[]> addresses = CompletableFuture.supplyAsync(() -> {
            try {
                return lookup.lookup(host);
            } catch (UnknownHostException unknown) {
                return new InetAddress[0];
            }
        }, LOOKUPS);
        try {
            InetAddress[] found = addresses.get(LOOKUP_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
            if (found.length == 0) {
                return Optional.empty();
            }
            boolean anyPublic = Arrays.stream(found).anyMatch(address -> AiResolvedScope.of(address) == AiResolvedScope.PUBLIC);
            return Optional.of(anyPublic ? AiResolvedScope.PUBLIC : AiResolvedScope.LOCAL);
        } catch (TimeoutException | ExecutionException slowOrFailed) {
            addresses.cancel(true);
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            addresses.cancel(true);
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static String unbracketed(String host) {
        return host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }
}
