package gg.modl.backend.auth.signin;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CredentialAttempts {
    static final BucketSpec PASSWORD_CLIENT = new BucketSpec("PASSWORD_CLIENT", 5, Duration.ofMinutes(15));
    static final BucketSpec PASSWORD_IDENTIFIER = new BucketSpec("PASSWORD_IDENTIFIER", 50, Duration.ofHours(1));
    static final BucketSpec PASSWORD_NETWORK_TRY = new BucketSpec("PASSWORD_NETWORK_TRY", 1, Duration.ofMinutes(15));
    static final BucketSpec SECOND_FACTOR_SHORT = new BucketSpec("SECOND_FACTOR_SHORT", 5, Duration.ofMinutes(15));
    static final BucketSpec SECOND_FACTOR_DAILY = new BucketSpec("SECOND_FACTOR_DAILY", 20, Duration.ofHours(24));
    static final BucketSpec EMAIL_CODE_CLIENT = new BucketSpec("EMAIL_CODE_CLIENT", 20, Duration.ofHours(24));
    private static final Duration SIGNED_IN_NETWORK_MEMORY = Duration.ofDays(30);
    private static final int MAX_SIGNED_IN_NETWORKS = 50_000;
    private static final String PAIR_SEPARATOR = "|";
    private static final AttemptPolicy PASSWORD =
        new AttemptPolicy(PASSWORD_CLIENT, Optional.of(PASSWORD_IDENTIFIER), Optional.of(PASSWORD_NETWORK_TRY));
    private static final AttemptPolicy EMAIL_CODE =
        new AttemptPolicy(EMAIL_CODE_CLIENT, Optional.empty(), Optional.empty());

    private final BucketPool bucketPool;
    private final Cache<String, Boolean> signedInNetworks = Caffeine.newBuilder()
        .maximumSize(MAX_SIGNED_IN_NETWORKS)
        .expireAfterWrite(SIGNED_IN_NETWORK_MEMORY)
        .build();

    public AttemptReservation reservePassword(String email, ClientNetwork network) {
        return reserve(PASSWORD, identityKey(email), network);
    }

    public AttemptReservation reserveEmailCode(String email, ClientNetwork network) {
        return reserve(EMAIL_CODE, identityKey(email), network);
    }

    public AttemptReservation reserveSecondFactor(String email) {
        String identity = identityKey(email);
        Bucket shortWindow = bucketPool.resolveBucket(SECOND_FACTOR_SHORT, identity);
        return reserveFirst(List.of(List.of(shortWindow, bucketPool.resolveBucket(SECOND_FACTOR_DAILY, identity))),
            shortWindow::reset);
    }

    private AttemptReservation reserve(AttemptPolicy policy, String identity, ClientNetwork network) {
        List<Bucket> identityBudget = policy.identityBudget()
            .map(spec -> List.of(bucketPool.resolveBucket(spec, identity)))
            .orElseGet(List::of);
        if (!network.identified()) {
            return reserveFirst(List.of(identityBudget), CredentialAttempts::noSuccessEffect);
        }
        String pairKey = identity + PAIR_SEPARATOR + network.key();
        Bucket pair = bucketPool.resolveBucket(policy.client(), pairKey);
        List<List<Bucket>> alternatives = new ArrayList<>();
        List<Bucket> budgeted = new ArrayList<>();
        budgeted.add(pair);
        budgeted.addAll(identityBudget);
        alternatives.add(budgeted);
        if (signedInNetworks.getIfPresent(pairKey) != null) {
            policy.signedInNetworkTry()
                .ifPresent(spec -> alternatives.add(List.of(pair, bucketPool.resolveBucket(spec, pairKey))));
        }
        return reserveFirst(alternatives, () -> signedIn(pair, pairKey));
    }

    private void signedIn(Bucket pair, String pairKey) {
        pair.reset();
        signedInNetworks.put(pairKey, Boolean.TRUE);
    }

    private static void noSuccessEffect() {
    }

    private static AttemptReservation reserveFirst(List<List<Bucket>> alternatives, Runnable onSuccess) {
        Duration shortestWait = Duration.ofNanos(Long.MAX_VALUE);
        for (List<Bucket> buckets : alternatives) {
            Optional<Duration> refusal = consumeAll(buckets);
            if (refusal.isEmpty()) {
                return new AttemptReservation(buckets, onSuccess);
            }
            if (refusal.get().compareTo(shortestWait) < 0) {
                shortestWait = refusal.get();
            }
        }
        throw AuthFailures.tooManyAttempts(shortestWait);
    }

    private static Optional<Duration> consumeAll(List<Bucket> buckets) {
        List<Bucket> consumed = new ArrayList<>();
        long longestWaitNanos = 0;
        for (Bucket bucket : buckets) {
            ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
            if (probe.isConsumed()) {
                consumed.add(bucket);
            } else {
                longestWaitNanos = Math.max(longestWaitNanos, probe.getNanosToWaitForRefill());
            }
        }
        if (consumed.size() < buckets.size()) {
            consumed.forEach(bucket -> bucket.addTokens(1));
            return Optional.of(Duration.ofNanos(longestWaitNanos));
        }
        return Optional.empty();
    }

    private static String identityKey(String email) {
        String identity = EmailAddressUtil.normalize(email);
        return identity == null ? "" : identity;
    }

    private record AttemptPolicy(BucketSpec client, Optional<BucketSpec> identityBudget,
                                 Optional<BucketSpec> signedInNetworkTry) {
    }
}
