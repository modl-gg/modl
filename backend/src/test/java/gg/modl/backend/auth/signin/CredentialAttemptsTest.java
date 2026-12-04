package gg.modl.backend.auth.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CredentialAttemptsTest {
    private static final ClientNetwork NETWORK = ClientNetwork.identifiedBy("203.0.113.7");
    private static final ClientNetwork OTHER_NETWORK = ClientNetwork.identifiedBy("198.51.100.9");
    private static final ClientNetwork UNIDENTIFIED = ClientNetwork.unidentifiedBehind("192.0.2.1");

    private final CredentialAttempts attempts = new CredentialAttempts(new BucketPool());

    @Test
    void fiveFailuresFromOneNetworkLockThatPairWithARetryAfter() {
        for (int attempt = 0; attempt < 5; attempt++) {
            attempts.reservePassword("mod@example.com", NETWORK);
        }

        assertThatThrownBy(() -> attempts.reservePassword("Mod@Example.com", NETWORK))
            .isInstanceOfSatisfying(TooManyRequestsException.class, refused -> {
                assertThat(refused.getMachineCode()).isEqualTo("TOO_MANY_ATTEMPTS");
                assertThat(refused.retryAfter()).isPresent();
            });
        attempts.reservePassword("mod@example.com", OTHER_NETWORK);
    }

    @Test
    void anUnidentifiedClientSkipsThePairBucketButStillSpendsTheIdentifierBudget() {
        for (int attempt = 0; attempt < 50; attempt++) {
            attempts.reservePassword("shared@example.com", UNIDENTIFIED);
        }

        assertThatThrownBy(() -> attempts.reservePassword("shared@example.com", UNIDENTIFIED))
            .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void aSpentAccountBudgetStillGivesANetworkThatSignedInBeforeOneTryPerWindow() {
        attempts.reservePassword("target@example.com", NETWORK).succeeded();
        exhaustAccountBudget("target@example.com");

        attempts.reservePassword("target@example.com", NETWORK);

        assertThatThrownBy(() -> attempts.reservePassword("target@example.com", NETWORK))
            .isInstanceOfSatisfying(TooManyRequestsException.class, refused -> {
                assertThat(refused.getMachineCode()).isEqualTo("TOO_MANY_ATTEMPTS");
                assertThat(refused.retryAfter()).isPresent();
            });
        assertThatThrownBy(() -> attempts.reservePassword("target@example.com", UNIDENTIFIED))
            .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void aSpentAccountBudgetRefusesEveryNetworkThatNeverSignedIn() {
        exhaustAccountBudget("target@example.com");

        for (int network = 0; network < 100; network++) {
            ClientNetwork guesser = ClientNetwork.identifiedBy("2001:db8:" + Integer.toHexString(network) + "::/64");
            assertThatThrownBy(() -> attempts.reservePassword("target@example.com", guesser))
                .isInstanceOf(TooManyRequestsException.class);
        }
    }

    @Test
    void anEmailCodeSignInAlsoKeepsThatNetworksTryOnASpentPasswordBudget() {
        attempts.reserveEmailCode("owner@example.com", NETWORK).succeeded();
        exhaustAccountBudget("owner@example.com");

        attempts.reservePassword("owner@example.com", NETWORK);
        assertThatThrownBy(() -> attempts.reservePassword("owner@example.com", OTHER_NETWORK))
            .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void aSuccessfulTryOnASpentAccountBudgetKeepsTheNetworksTry() {
        attempts.reservePassword("owner@example.com", NETWORK).succeeded();
        exhaustAccountBudget("owner@example.com");

        attempts.reservePassword("owner@example.com", NETWORK).succeeded();

        attempts.reservePassword("owner@example.com", NETWORK);
    }

    @Test
    void emailCodeFailuresFromOneIdentifiedNetworkLockOnlyThatPair() {
        for (int attempt = 0; attempt < CredentialAttempts.EMAIL_CODE_CLIENT.capacity(); attempt++) {
            attempts.reserveEmailCode("owner@example.com", NETWORK);
        }

        assertThatThrownBy(() -> attempts.reserveEmailCode("Owner@Example.com", NETWORK))
            .isInstanceOfSatisfying(TooManyRequestsException.class, refused -> {
                assertThat(refused.getMachineCode()).isEqualTo("TOO_MANY_ATTEMPTS");
                assertThat(refused.retryAfter()).isPresent();
            });
        attempts.reserveEmailCode("owner@example.com", OTHER_NETWORK);
        attempts.reserveEmailCode("owner@example.com", UNIDENTIFIED);
    }

    @Test
    void unidentifiedEmailCodeFailuresNeverLockTheSharedPeerOutOfTheAccount() {
        for (int attempt = 0; attempt < CredentialAttempts.EMAIL_CODE_CLIENT.capacity() * 3; attempt++) {
            attempts.reserveEmailCode("owner@example.com", UNIDENTIFIED);
        }

        attempts.reserveEmailCode("Owner@Example.com", UNIDENTIFIED).succeeded();
        attempts.reserveEmailCode("owner@example.com", ClientNetwork.identifiedBy("192.0.2.1"));
    }

    @Test
    void unidentifiedEmailCodeFailuresNeverSpendAnIdentifiedNetworksBudget() {
        for (int attempt = 0; attempt < CredentialAttempts.EMAIL_CODE_CLIENT.capacity(); attempt++) {
            attempts.reserveEmailCode("owner@example.com", ClientNetwork.unidentifiedBehind("203.0.113.7"));
        }

        for (int attempt = 0; attempt < CredentialAttempts.EMAIL_CODE_CLIENT.capacity(); attempt++) {
            attempts.reserveEmailCode("owner@example.com", NETWORK);
        }
    }

    @Test
    void anUnidentifiedSignInDoesNotEarnTheNetworksTry() {
        attempts.reserveEmailCode("owner@example.com", UNIDENTIFIED).succeeded();
        exhaustAccountBudget("owner@example.com");

        assertThatThrownBy(() -> attempts.reservePassword("owner@example.com", ClientNetwork.identifiedBy("192.0.2.1")))
            .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void refundedAndSuccessfulAttemptsGiveTheirTokensBack() {
        for (int attempt = 0; attempt < 20; attempt++) {
            attempts.reservePassword("refund@example.com", NETWORK).refund();
        }
        for (int attempt = 0; attempt < 4; attempt++) {
            attempts.reservePassword("success@example.com", NETWORK);
        }
        attempts.reservePassword("success@example.com", NETWORK).succeeded();

        for (int attempt = 0; attempt < 5; attempt++) {
            attempts.reservePassword("success@example.com", NETWORK);
        }
    }

    @Test
    void secondFactorCodesHaveTheirOwnShortWindow() {
        for (int attempt = 0; attempt < 5; attempt++) {
            attempts.reserveSecondFactor("mod@example.com");
        }

        assertThatThrownBy(() -> attempts.reserveSecondFactor("mod@example.com")).isInstanceOf(TooManyRequestsException.class);
        attempts.reservePassword("mod@example.com", NETWORK);
    }

    @Test
    void concurrentReservationsNeverAdmitMoreThanTheCapacity() throws InterruptedException {
        ExecutorService callers = Executors.newFixedThreadPool(8);
        AtomicInteger admitted = new AtomicInteger();
        for (int call = 0; call < 40; call++) {
            callers.execute(() -> {
                try {
                    attempts.reserveSecondFactor("race@example.com");
                    admitted.incrementAndGet();
                } catch (TooManyRequestsException refused) {
                    return;
                }
            });
        }
        callers.shutdown();
        callers.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(admitted.get()).isEqualTo(5);
    }

    private void exhaustAccountBudget(String email) {
        for (int attempt = 0; attempt < CredentialAttempts.PASSWORD_IDENTIFIER.capacity(); attempt++) {
            attempts.reservePassword(email, UNIDENTIFIED);
        }
    }
}
