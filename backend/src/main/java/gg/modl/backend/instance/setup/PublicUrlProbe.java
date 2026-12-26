package gg.modl.backend.instance.setup;

import gg.modl.address.IpLiteral;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.net.GuardedHttpClients;
import gg.modl.backend.infrastructure.net.GuardedHttpClients.Limits;
import gg.modl.backend.infrastructure.net.RequestDeadline;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HeaderElements;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class PublicUrlProbe {
    static final String PROBE_PATH = "/probe/";
    private static final String RATE_LIMITED = "RATE_LIMITED";
    private static final List<String> LOOPBACK_ADDRESSES = List.of("127.0.0.1", "[::1]");
    private static final Duration DEADLINE = Duration.ofSeconds(3);
    private static final Timeout TIMEOUT = Timeout.ofSeconds(3);
    private static final Duration NONCE_LIFETIME = Duration.ofSeconds(10);
    private static final int MAX_OUTSTANDING_PROBES = 32;
    private static final Limits LIMITS =
        new Limits(TIMEOUT, TIMEOUT, TIMEOUT, null, MAX_OUTSTANDING_PROBES, MAX_OUTSTANDING_PROBES, false);

    private final IdGenerator idGenerator;
    private final Clock clock;
    private final CloseableHttpClient client;
    private final Map<String, Instant> outstanding = new ConcurrentHashMap<>();

    @Autowired
    public PublicUrlProbe(IdGenerator idGenerator, Clock clock) {
        this(idGenerator, clock, SystemDefaultDnsResolver.INSTANCE);
    }

    PublicUrlProbe(IdGenerator idGenerator, Clock clock, DnsResolver resolver) {
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.client = GuardedHttpClients.create(resolver, LIMITS);
    }

    public PublicUrlCheck check(String url) {
        Optional<HttpOrigin> origin = HttpOrigin.parseExact(url);
        if (origin.isEmpty()) {
            return PublicUrlCheck.invalid();
        }
        return new PublicUrlCheck(probe(origin.get()), origin.get().value());
    }

    public boolean recognizes(String nonce) {
        Instant issuedAt = outstanding.get(nonce);
        return issuedAt != null && issuedAt.plus(NONCE_LIFETIME).isAfter(clock.instant());
    }

    private PublicUrlVerdict probe(HttpOrigin origin) {
        Instant now = clock.instant();
        outstanding.values().removeIf(issuedAt -> !issuedAt.plus(NONCE_LIFETIME).isAfter(now));
        if (outstanding.size() >= MAX_OUTSTANDING_PROBES) {
            throw new TooManyRequestsException("Too many address checks are running; try again in a few seconds", RATE_LIMITED,
                NONCE_LIFETIME);
        }
        String nonce = idGenerator.generateToken();
        outstanding.put(nonce, now);
        try {
            PublicUrlVerdict verdict = PublicUrlVerdict.UNREACHABLE;
            for (HttpOrigin candidate : addressesOf(origin)) {
                PublicUrlVerdict answered = send(candidate, nonce);
                if (answered == PublicUrlVerdict.REACHABLE) {
                    return answered;
                }
                if (answered == PublicUrlVerdict.OTHER_SERVICE) {
                    verdict = answered;
                }
            }
            return verdict;
        } finally {
            outstanding.remove(nonce);
        }
    }

    static List<HttpOrigin> addressesOf(HttpOrigin origin) {
        if (!origin.namesLoopback()) {
            return List.of(origin);
        }
        List<HttpOrigin> addresses = new ArrayList<>();
        addresses.add(origin);
        LOOPBACK_ADDRESSES.forEach(address -> addresses.add(origin.withHost(address)));
        return List.copyOf(addresses);
    }

    private PublicUrlVerdict send(HttpOrigin origin, String nonce) {
        HttpGet request = new HttpGet(RESTMappingV1.PUBLIC_SETUP + PROBE_PATH + nonce);
        request.setHeader(HttpHeaders.CONNECTION, HeaderElements.CLOSE);
        HttpHost target = new HttpHost(origin.scheme(), IpLiteral.withoutBrackets(origin.host()), origin.port());
        try (RequestDeadline deadline = RequestDeadline.start(request, DEADLINE)) {
            ClassicHttpResponse response = client.executeOpen(target, request, null);
            int status = response.getCode();
            abandon(request, response);
            return status == HttpStatus.SC_NO_CONTENT ? PublicUrlVerdict.REACHABLE : PublicUrlVerdict.OTHER_SERVICE;
        } catch (IOException e) {
            return PublicUrlVerdict.UNREACHABLE;
        }
    }

    private static void abandon(HttpGet request, ClassicHttpResponse response) {
        request.abort();
        try {
            response.close();
        } catch (IOException e) {
            log.debug("Could not close the answer of an address check", e);
        }
    }

    @PreDestroy
    void close() {
        client.close(CloseMode.IMMEDIATE);
    }
}
