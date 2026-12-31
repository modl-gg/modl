package gg.modl.backend.appeal.service;

import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.ratelimit.NetworkBudget;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AppealCodeBudgets {
    static final BucketSpec GUESSES_PER_NETWORK = daily("APPEAL_CODE_GUESSES", 5);
    static final BucketSpec GUESSES_PER_IPV6_SITE = daily("APPEAL_CODE_SITE_GUESSES", 100);
    static final BucketSpec GUESSES_PER_IPV6_PROVIDER = daily("APPEAL_CODE_PROVIDER_GUESSES", 1_000);
    static final BucketSpec CHAT_CODES_PER_PUNISHMENT = daily("APPEAL_CODE_CHAT", 10);
    private static final NetworkBudget GUESSES =
        new NetworkBudget(GUESSES_PER_NETWORK, GUESSES_PER_IPV6_SITE, GUESSES_PER_IPV6_PROVIDER);

    private final BucketPool bucketPool;

    Guess guess(String punishmentId, ClientNetwork client) {
        return new Guess(GUESSES.buckets(bucketPool, punishmentId + "|", client));
    }

    boolean mayTellInChat(String punishmentId) {
        return bucketPool.resolveBucket(CHAT_CODES_PER_PUNISHMENT, punishmentId).tryConsume(1);
    }

    private static BucketSpec daily(String namespace, int capacity) {
        return new BucketSpec(namespace, capacity, Duration.ofHours(24));
    }

    record Guess(List<Bucket> buckets) {
        boolean take() {
            for (int taken = 0; taken < buckets.size(); taken++) {
                if (!buckets.get(taken).tryConsume(1)) {
                    buckets.subList(0, taken).forEach(bucket -> bucket.addTokens(1));
                    return false;
                }
            }
            return true;
        }

        void giveBack() {
            buckets.forEach(bucket -> bucket.addTokens(1));
        }

        Duration blockedFor() {
            return Duration.ofNanos(buckets.stream()
                .mapToLong(bucket -> bucket.estimateAbilityToConsume(1).getNanosToWaitForRefill())
                .max()
                .orElse(0));
        }
    }
}
