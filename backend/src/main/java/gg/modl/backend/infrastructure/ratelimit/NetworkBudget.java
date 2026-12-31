package gg.modl.backend.infrastructure.ratelimit;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import io.github.bucket4j.Bucket;
import java.util.ArrayList;
import java.util.List;

public record NetworkBudget(BucketSpec perNetwork, BucketSpec perIpv6Site, BucketSpec perIpv6Provider) {
    private static final int IPV6_SITE_BITS = 48;
    private static final int IPV6_PROVIDER_BITS = 32;

    public List<Bucket> buckets(BucketPool pool, String keyPrefix, ClientNetwork client) {
        List<Bucket> buckets = new ArrayList<>();
        if (!client.identified()) {
            return buckets;
        }
        String network = client.key();
        buckets.add(pool.resolveBucket(perNetwork, keyPrefix + network));
        ClientNetworks.widerIpv6(network, IPV6_SITE_BITS)
            .ifPresent(site -> buckets.add(pool.resolveBucket(perIpv6Site, keyPrefix + site)));
        ClientNetworks.widerIpv6(network, IPV6_PROVIDER_BITS)
            .ifPresent(provider -> buckets.add(pool.resolveBucket(perIpv6Provider, keyPrefix + provider)));
        return buckets;
    }
}
