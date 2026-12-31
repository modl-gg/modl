package gg.modl.backend.ticket.access;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeConditions;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.email.EmailHTMLTemplate;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static gg.modl.backend.database.jooq.Tables.TICKET_VERIFICATIONS;
import static gg.modl.backend.ticket.TicketHarness.NOW;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.database.jooq.tables.records.TicketVerificationsRecord;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;

class TicketEmailVerificationServiceTest {
    private static final String TICKET = "SUPPORT-100001";
    private static final Ticket RECORD = Ticket.builder().id(TICKET).build();
    private static final String CODE = "123456";
    private static final String NETWORK = "203.0.113.7";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final OneTimeCodeCodec codec = new OneTimeCodeCodec(() -> "test-secret");
    private final EmailService emailService = mock(EmailService.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aFailedVerificationIsCountedOnce(DialectTarget target) {
        try (TicketHarness harness = withCode(target)) {
            assertRefused(service(harness), "000000", NETWORK);

            assertEquals(1, harness.database().dsl().fetchSingle(TICKET_VERIFICATIONS, TICKET_VERIFICATIONS.CODE_HASH.isNotNull())
                .getFailedAttempts());
        }
    }

    @SqlContractTest
    void theIssuedTokenIsStoredOnlyAsAHash(DialectTarget target) {
        try (TicketHarness harness = withCode(target)) {
            TicketEmailVerificationService service = service(harness);

            String token = service.verifyCode(server, RECORD, CODE, NETWORK);

            TicketVerificationsRecord stored = harness.database().dsl().fetchSingle(TICKET_VERIFICATIONS);
            assertEquals(DigestUtils.sha256Hex(token), stored.getTokenHash());
            assertNull(stored.getCodeHash());
            assertTrue(service.validateToken(server, TICKET, token));
            assertFalse(service.validateToken(server, TICKET, stored.getTokenHash()));

            harness.database().clock().advance(Duration.ofSeconds(301));
            assertTrue(service.validateToken(server, TICKET, token));
            harness.database().clock().advance(Duration.ofHours(24));
            assertFalse(service.validateToken(server, TICKET, token));
        }
    }

    @SqlContractTest
    void theCodeStaysShortLivedAndSingleUse(DialectTarget target) {
        try (TicketHarness harness = withCode(target)) {
            TicketEmailVerificationService service = service(harness);
            service.verifyCode(server, RECORD, CODE, NETWORK);
            assertRefused(service, CODE, NETWORK);
        }
        try (TicketHarness harness = withCode(target, dataDirectory.resolve("expired"))) {
            harness.database().clock().advance(Duration.ofSeconds(301));
            assertRefused(service(harness), CODE, NETWORK);
        }
    }

    @SqlContractTest
    void sendingStoresAHashedCodeForTheNormalisedEmail(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket(TICKET).data(Map.of("creatorEmail", " Player@Example.com ")));

            service(harness).sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK));

            TicketVerificationsRecord stored = harness.database().dsl().fetchSingle(TICKET_VERIFICATIONS);
            assertEquals("player@example.com", stored.getEmail());
            assertEquals(codec.hash("000000").length(), stored.getCodeHash().length());
            assertEquals(NOW.plusSeconds(300), stored.getExpiresAt());
        }
    }

    @SqlContractTest
    void anInvalidStoredEmailNeverReachesTheTable(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket(TICKET).data(Map.of("creatorEmail", "x".repeat(300) + "@example.com")));

            assertThrows(ValidationException.class,
                () -> service(harness).sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK)));

            assertEquals(0, harness.database().dsl().fetchCount(TICKET_VERIFICATIONS));
            verifyNoInteractions(emailService);
        }
    }

    @SqlContractTest
    void aNewCodeCanBeAskedForOnlyAfterTheCooldown(DialectTarget target) {
        try (TicketHarness harness = withContact(target)) {
            TicketEmailVerificationService service = service(harness);
            service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK));

            assertThatThrownBy(() -> service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK)))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(TicketEmailVerificationService.RESEND_COOLDOWN_CODE);

            harness.database().clock().advance(Duration.ofSeconds(61));
            service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK));
            verify(emailService, times(2)).send(anyString(), any(EmailHTMLTemplate.HTMLEmail.class));
        }
    }

    @SqlContractTest
    void wrongGuessesCountAcrossNewCodesUntilTheRecordIsLocked(DialectTarget target) {
        try (TicketHarness harness = withContact(target)) {
            TicketEmailVerificationService service = service(harness);
            int perCode = OneTimeCodeConditions.MAX_FAILED_ATTEMPTS;
            int rounds = 20 / perCode;
            for (int round = 0; round < rounds; round++) {
                service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK));
                int guesses = round < rounds - 1 ? perCode + 2 : perCode;
                for (int guess = 0; guess < guesses; guess++) {
                    assertRefused(service, "000000", "198.51.100." + round + guess);
                }
                harness.database().clock().advance(Duration.ofSeconds(61));
            }

            assertThatThrownBy(() -> service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK)))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(TicketEmailVerificationService.FAILURE_BUDGET_CODE);
            harness.verifications().replaceCode(new TicketVerificationRecord(
                "planted", TICKET, null, codec.hash(CODE), "player@example.com", 0, harness.database().clock().instant().plusSeconds(300)));
            assertThatThrownBy(() -> service.verifyCode(server, RECORD, CODE, NETWORK))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(TicketEmailVerificationService.FAILURE_BUDGET_CODE);
            assertTrue(harness.database().dsl().fetchExists(TICKET_VERIFICATIONS,
                TICKET_VERIFICATIONS.CODE_HASH.eq(codec.hash(CODE))));
        }
    }

    @SqlContractTest
    void oneNetworkSpendsOnlyItsOwnShareSoTheOwnerCanStillVerify(DialectTarget target) {
        try (TicketHarness harness = withCode(target)) {
            TicketEmailVerificationService service = service(harness);
            for (int guess = 0; guess < VerificationClientBudgets.FAILURES_PER_NETWORK.capacity(); guess++) {
                assertRefused(service, "000000", "192.0.2.66");
            }

            assertThatThrownBy(() -> service.verifyCode(server, RECORD, "000000", "192.0.2.66"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(TicketEmailVerificationService.FAILURE_BUDGET_CODE);
            harness.verifications().replaceCode(new TicketVerificationRecord(
                "fresh", TICKET, null, codec.hash(CODE), "player@example.com", 0, NOW.plusSeconds(300)));
            assertNotNull(service.verifyCode(server, RECORD, CODE, NETWORK));
        }
    }

    @SqlContractTest
    void aRecordGetsOnlyABoundedNumberOfCodeMailsPerDay(DialectTarget target) {
        try (TicketHarness harness = withContact(target)) {
            TicketEmailVerificationService service = service(harness);
            int strangers = VerificationClientBudgets.SENDS_PER_RECORD.capacity();
            for (int send = 0; send < strangers; send++) {
                service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy("198.51.100." + send));
                harness.database().clock().advance(Duration.ofSeconds(61));
            }

            assertThatThrownBy(() -> service.sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK)))
                .isInstanceOf(TooManyRequestsException.class);
            service.sendVerificationCode(server, harness.stored(TICKET), true, ClientNetwork.identifiedBy(NETWORK));
            verify(emailService, times(strangers + 1)).send(anyString(), any(EmailHTMLTemplate.HTMLEmail.class));
        }
    }

    @SqlContractTest
    void oneNetworkCannotFillAnotherPersonsMailboxThroughManyRecords(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            TicketEmailVerificationService service = service(harness);
            int allowed = VerificationClientBudgets.SENDS_PER_RECIPIENT_NETWORK.capacity();
            for (int number = 0; number <= allowed; number++) {
                harness.insert(ticket("SUPPORT-" + number).data(Map.of("creatorEmail", "player@example.com")));
            }
            for (int number = 0; number < allowed; number++) {
                service.sendVerificationCode(server, harness.stored("SUPPORT-" + number), true, ClientNetwork.identifiedBy(NETWORK));
            }

            assertThatThrownBy(() -> service.sendVerificationCode(server, harness.stored("SUPPORT-" + allowed), true, ClientNetwork.identifiedBy(NETWORK)))
                .isInstanceOf(TooManyRequestsException.class);
            service.sendVerificationCode(server, harness.stored("SUPPORT-" + allowed), true, ClientNetwork.identifiedBy("198.51.100.1"));
        }
    }

    @SqlContractTest
    void oneNetworkCannotMailManyPeopleUnlessItStandsForManyVisitors(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            TicketEmailVerificationService service = service(harness);
            int allowed = VerificationClientBudgets.SENDS_PER_NETWORK.capacity();
            for (int number = 0; number <= allowed; number++) {
                harness.insert(ticket("SUPPORT-" + number).data(Map.of("creatorEmail", "player" + number + "@example.com")));
            }
            for (int number = 0; number < allowed; number++) {
                service.sendVerificationCode(server, harness.stored("SUPPORT-" + number), true, ClientNetwork.identifiedBy(NETWORK));
            }
            Ticket next = harness.stored("SUPPORT-" + allowed);

            assertThatThrownBy(() -> service.sendVerificationCode(server, next, true, ClientNetwork.identifiedBy(NETWORK)))
                .isInstanceOf(TooManyRequestsException.class);
            service.sendVerificationCode(server, next, true, ClientNetwork.unidentifiedBehind(NETWORK));
        }
    }

    @SqlContractTest
    void theAnswerHintsTheAddressTheCodeWentTo(DialectTarget target) {
        try (TicketHarness harness = withContact(target)) {
            VerificationCodeSent sent = service(harness).sendVerificationCode(server, harness.stored(TICKET), false, ClientNetwork.identifiedBy(NETWORK));

            assertEquals("p***@e***.com", sent.emailHint());
        }
    }

    private void assertRefused(TicketEmailVerificationService service, String code, String network) {
        ForbiddenException refused = assertThrows(ForbiddenException.class, () -> service.verifyCode(server, RECORD, code, network));
        assertEquals(TicketEmailVerificationService.INVALID_CODE, refused.getMachineCode());
    }

    private TicketHarness withContact(DialectTarget target) {
        TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection());
        harness.insert(ticket(TICKET).data(Map.of("creatorEmail", "player@example.com")));
        return harness;
    }

    private TicketHarness withCode(DialectTarget target) {
        return withCode(target, dataDirectory);
    }

    private TicketHarness withCode(DialectTarget target, Path directory) {
        TicketHarness harness = TicketHarness.start(target, directory, new RetryInjection());
        harness.insert(ticket(TICKET));
        harness.verifications().replaceCode(new TicketVerificationRecord(
            "code", TICKET, null, codec.hash(CODE), "player@example.com", 0, NOW.plusSeconds(300)));
        return harness;
    }

    private TicketEmailVerificationService service(TicketHarness harness) {
        return service(harness, new VerificationClientBudgets(new BucketPool()));
    }

    private TicketEmailVerificationService service(TicketHarness harness, VerificationClientBudgets budgets) {
        return new TicketEmailVerificationService(harness.verifications(), emailService,
            new TicketEmailVerificationConfiguration(), codec, budgets, harness.database().unitOfWork(), harness.database().clock());
    }
}
