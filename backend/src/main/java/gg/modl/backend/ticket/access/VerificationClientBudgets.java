package gg.modl.backend.ticket.access;

import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.ratelimit.NetworkBudget;
import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VerificationClientBudgets {
    static final BucketSpec FAILURES_PER_NETWORK = daily("TICKET_VERIFICATION_FAILURES", 5);
    static final BucketSpec SENDS_PER_RECORD = daily("TICKET_VERIFICATION_SENDS", 10);
    static final BucketSpec KEYED_SENDS_PER_RECORD = daily("TICKET_VERIFICATION_KEYED_SENDS", 10);
    static final BucketSpec SENDS_PER_RECIPIENT_NETWORK = daily("TICKET_VERIFICATION_RECIPIENT_NETWORK_SENDS", 5);
    static final BucketSpec SENDS_PER_RECIPIENT = daily("TICKET_VERIFICATION_RECIPIENT_SENDS", 20);
    static final BucketSpec SENDS_PER_NETWORK = daily("TICKET_VERIFICATION_NETWORK_SENDS", 50);
    static final BucketSpec SENDS_PER_IPV6_SITE = daily("TICKET_VERIFICATION_SITE_SENDS", 250);
    static final BucketSpec SENDS_PER_IPV6_PROVIDER = daily("TICKET_VERIFICATION_PROVIDER_SENDS", 5_000);
    private static final NetworkBudget CLIENT_SENDS =
        new NetworkBudget(SENDS_PER_NETWORK, SENDS_PER_IPV6_SITE, SENDS_PER_IPV6_PROVIDER);

    private final BucketPool bucketPool;

    public boolean mayTryAnotherCode(String recordId, String clientNetwork) {
        return failures(recordId, clientNetwork).getAvailableTokens() > 0;
    }

    public void chargeWrongCode(String recordId, String clientNetwork) {
        failures(recordId, clientNetwork).tryConsume(1);
    }

    public Optional<Duration> sendBlockedFor(CodeRequest request) {
        return sends(request).stream()
            .flatMap(VerificationClientBudgets::waitOf)
            .max(Comparator.naturalOrder());
    }

    public void chargeSend(CodeRequest request) {
        sends(request).forEach(bucket -> bucket.tryConsume(1));
    }

    private static Stream<Duration> waitOf(Bucket bucket) {
        long waitNanos = bucket.estimateAbilityToConsume(1).getNanosToWaitForRefill();
        return waitNanos > 0 ? Stream.of(Duration.ofNanos(waitNanos)) : Stream.empty();
    }

    private List<Bucket> sends(CodeRequest request) {
        String recipient = DigestUtils.sha256Hex(request.recipient());
        List<Bucket> sends = new ArrayList<>(List.of(
            bucketPool.resolveBucket(request.holdsAccessKey() ? KEYED_SENDS_PER_RECORD : SENDS_PER_RECORD, request.recordId()),
            bucketPool.resolveBucket(SENDS_PER_RECIPIENT_NETWORK, recipient + "|" + request.clientNetwork().key()),
            bucketPool.resolveBucket(SENDS_PER_RECIPIENT, recipient)));
        sends.addAll(CLIENT_SENDS.buckets(bucketPool, "", request.clientNetwork()));
        return sends;
    }

    private Bucket failures(String recordId, String clientNetwork) {
        return bucketPool.resolveBucket(FAILURES_PER_NETWORK, recordId + "|" + clientNetwork);
    }

    private static BucketSpec daily(String namespace, int capacity) {
        return new BucketSpec(namespace, capacity, Duration.ofHours(24));
    }

    public record CodeRequest(String recordId, String recipient, ClientNetwork clientNetwork, boolean holdsAccessKey) {
        @Override
        public String toString() {
            return "CodeRequest[recordId=" + recordId + "]";
        }
    }
}
