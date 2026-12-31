package gg.modl.backend.ticket.access;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import gg.modl.backend.ticket.access.VerificationClientBudgets.CodeRequest;
import org.junit.jupiter.api.Test;

class VerificationClientBudgetsTest {
    private final VerificationClientBudgets budgets = new VerificationClientBudgets(new BucketPool());

    @Test
    void manyNetworksOfOneIpv6SiteShareAMailBudgetThatItsNeighborsDoNotSpend() {
        int allowed = VerificationClientBudgets.SENDS_PER_IPV6_SITE.capacity();
        for (int number = 0; number < allowed; number++) {
            budgets.chargeSend(request("2001:db8:1:" + Integer.toHexString(number) + "::1", number));
        }

        assertThat(budgets.sendBlockedFor(request("2001:db8:1:ffff::1", allowed))).isPresent();
        assertThat(budgets.sendBlockedFor(request("2001:db8:2:1::1", allowed))).isEmpty();
    }

    @Test
    void manySitesOfOneIpv6ProviderShareTheWidestMailBudget() {
        int allowed = VerificationClientBudgets.SENDS_PER_IPV6_PROVIDER.capacity();
        for (int number = 0; number < allowed; number++) {
            budgets.chargeSend(request("2001:db8:" + Integer.toHexString(number) + "::1", number));
        }

        assertThat(budgets.sendBlockedFor(request("2001:db8:ffff::1", allowed))).isPresent();
        assertThat(budgets.sendBlockedFor(request("2001:db9::1", allowed))).isEmpty();
    }

    private static CodeRequest request(String address, int number) {
        return new CodeRequest("SUPPORT-" + number, "player" + number + "@example.com",
            ClientNetwork.identifiedBy(ClientNetworks.keyOf(address)), true);
    }
}
