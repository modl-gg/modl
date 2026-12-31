package gg.modl.backend.appeal.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import org.junit.jupiter.api.Test;

class AppealCodeBudgetsTest {
    private static final String PUNISHMENT = "ABCDEFGH";

    private final AppealCodeBudgets budgets = new AppealCodeBudgets(new BucketPool());

    @Test
    void manyNetworksOfOneIpv6SiteShareAWiderBudget() {
        int taken = 0;
        for (int network = 0; network < 200; network++) {
            if (budgets.guess(PUNISHMENT, network("2001:db8:1:" + Integer.toHexString(network) + "::1")).take()) {
                taken++;
            }
        }

        assertThat(taken).isEqualTo(AppealCodeBudgets.GUESSES_PER_IPV6_SITE.capacity());
        assertThat(budgets.guess(PUNISHMENT, network("2001:db8:2:1::1")).take()).isTrue();
    }

    @Test
    void manySitesOfOneIpv6ProviderShareTheWidestBudget() {
        int taken = 0;
        for (int site = 0; site < 1_500; site++) {
            if (budgets.guess(PUNISHMENT, network("2001:db8:" + Integer.toHexString(site) + "::1")).take()) {
                taken++;
            }
        }

        assertThat(taken).isEqualTo(AppealCodeBudgets.GUESSES_PER_IPV6_PROVIDER.capacity());
        assertThat(budgets.guess(PUNISHMENT, network("2001:db9::1")).take()).isTrue();
        assertThat(budgets.guess("OTHERBAN", network("2001:db8::1")).take()).isTrue();
    }

    @Test
    void aGuessGivenBackCanBeTakenAgain() {
        for (int i = 0; i < 20; i++) {
            AppealCodeBudgets.Guess guess = budgets.guess(PUNISHMENT, ClientNetwork.identifiedBy("203.0.113.7"));
            assertThat(guess.take()).isTrue();
            guess.giveBack();
        }
    }

    @Test
    void visitorsBehindAnUnknownAddressShareNoLockout() {
        for (int i = 0; i < 50; i++) {
            assertThat(budgets.guess(PUNISHMENT, ClientNetwork.unidentifiedBehind("127.0.0.1")).take()).isTrue();
        }
    }

    private static ClientNetwork network(String address) {
        return ClientNetwork.identifiedBy(ClientNetworks.keyOf(address));
    }
}
