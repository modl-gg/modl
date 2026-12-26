package gg.modl.backend.auth;

import static gg.modl.backend.database.jooq.Tables.PANEL_SESSIONS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.password.PasswordHasher;
import gg.modl.backend.auth.password.PasswordVerification;
import gg.modl.backend.auth.repository.AuthRepositories;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.IssuedSession;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.auth.settings.SignInSettings;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.auth.signin.AccountFactors;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.CredentialProof;
import gg.modl.backend.auth.signin.EmailChangeProof;
import gg.modl.backend.auth.signin.Reauthentication;
import gg.modl.backend.auth.signin.SecondFactorChallenges;
import gg.modl.backend.auth.signin.SecondFactorPolicy;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.auth.signin.SignInCompletion;
import gg.modl.backend.auth.totp.SecondFactorVerifier;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.InstanceService;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.service.MinecraftAccountAssignments;
import gg.modl.backend.staff.service.StaffProfileService;
import gg.modl.backend.support.CommittedAudits;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class EmailChangeServiceContractTest {
    private static final String CURRENT = "owner@example.com";
    private static final String NEXT = "next@example.com";
    private static final String CODE = "123456";

    private final Server server = TestServers.server("Server", CURRENT);
    private final PermissionService permissionService = mock(PermissionService.class);
    private final AuthService authService = mock(AuthService.class);
    private final StaffProfileService staffProfileService = mock(StaffProfileService.class);
    private final InstanceService instanceService = mock(InstanceService.class);
    private final EmailService emailService = mock(EmailService.class);
    private CommittedAudits audits;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theOwnerMovesWithExactlyOneNewSessionEvenWhenTheUnitRetries(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            SessionService sessions = sessions(database);
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.PASSWORD, true, null, null);
            givenAVerifiedOwner();

            IssuedSession issued = service(database, sessions).changeEmail(server, current.session(), NEXT, CODE, CredentialProof.NONE, SignInClient.unidentified());

            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).isEmpty();
            assertThat(sessions.findAllSessionsForEmail(server, NEXT)).hasSize(1);
            assertThat(sessions.authenticate(server, issued.session().getId(), issued.sessionKey())).isPresent();
            assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(CURRENT, "Changed their account email"));
        }
    }

    @SqlContractTest
    void thePasswordMovesWithTheAccountAndTheVerifiedFlagNeedsAnAuthenticator(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            AuthRepositories repositories = AuthRepositories.on(database);
            repositories.passwords().replace(CURRENT, "owner-hash", database.clock().instant());
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.PASSWORD, true, null, null);
            givenAVerifiedOwner();

            IssuedSession issued = service(database, sessions).changeEmail(server, current.session(), NEXT, CODE, CredentialProof.NONE,
                SignInClient.unidentified());

            assertThat(repositories.passwords().findPasswordHash(NEXT)).contains("owner-hash");
            assertThat(repositories.passwords().findPasswordHash(CURRENT)).isEmpty();
            assertThat(issued.session().getAuthMethod()).isEqualTo(AuthMethod.PASSWORD);
            assertThat(issued.session().isSecondFactorVerified()).isFalse();
        }
    }

    @SqlContractTest
    void aFailedOwnerUpdateKeepsTheOldSessionsAndCreatesNone(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.PASSWORD, true, null, null);
            givenAVerifiedOwner();
            when(instanceService.changeAdminEmail(NEXT)).thenThrow(new IllegalStateException("instance update failed"));

            assertThatThrownBy(() -> service(database, sessions).changeEmail(server, current.session(), NEXT, CODE, CredentialProof.NONE, SignInClient.unidentified()))
                .hasMessageContaining("instance update failed");

            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).hasSize(1);
            assertThat(sessions.findAllSessionsForEmail(server, NEXT)).isEmpty();
            assertThat(database.dsl().fetchCount(PANEL_SESSIONS)).isEqualTo(1);
            assertThat(audits.entries()).isEmpty();
            verify(authService).verifyCode(server, NEXT, AuthCodePurpose.EMAIL_CHANGE, CODE);
        }
    }

    @SqlContractTest
    void aWrongCodeChangesNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.PASSWORD, true, null, null);
            when(permissionService.isSuperAdmin(server, CURRENT)).thenReturn(true);

            assertThatThrownBy(() -> service(database, sessions).changeEmail(server, current.session(), NEXT, "000000", CredentialProof.NONE, SignInClient.unidentified()))
                .hasMessage("Invalid or expired verification code.");

            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).hasSize(1);
            verify(instanceService, never()).changeAdminEmail(NEXT);
        }
    }

    @SqlContractTest
    void aCodeGoesToTheCurrentAddressOnlyWhenItIsTheProofTheAccountNeeds(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Reauthentication reauthentication = mock(Reauthentication.class);
            EmailChangeService service = service(database, sessions(database), reauthentication);

            when(reauthentication.emailChangeProof(CURRENT)).thenReturn(EmailChangeProof.CURRENT_ADDRESS_CODE);
            service.sendChangeCode(server, CURRENT, NEXT);
            when(reauthentication.emailChangeProof(CURRENT)).thenReturn(EmailChangeProof.PASSWORD);
            service.sendChangeCode(server, CURRENT, NEXT);

            InOrder codes = inOrder(authService);
            codes.verify(authService).sendEmailChangeApprovalCode(server, CURRENT);
            codes.verify(authService, times(2)).sendEmailChangeCode(server, NEXT);
            verify(authService, times(1)).sendEmailChangeApprovalCode(server, CURRENT);
        }
    }

    @SqlContractTest
    void aConfiguredOwnerEmailIsRefusedWithItsCodeAndSendsNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.PASSWORD, true, null, null);
            givenAVerifiedOwner();
            EmailChangeService service = service(database, sessions, authService, mock(Reauthentication.class),
                new InstanceProperties(null, CURRENT, null, null, null, null));

            assertThatThrownBy(() -> service.sendChangeCode(server, CURRENT, NEXT))
                .isInstanceOf(ConflictException.class)
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(AuthFailures.OWNER_EMAIL_MANAGED_BY_CONFIG);
            assertThatThrownBy(() -> service.changeEmail(server, current.session(), NEXT, CODE, CredentialProof.NONE,
                SignInClient.unidentified()))
                .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
                .isEqualTo(AuthFailures.OWNER_EMAIL_MANAGED_BY_CONFIG);

            verify(authService, never()).sendEmailChangeCode(server, NEXT);
            verify(instanceService, never()).changeAdminEmail(NEXT);
            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).hasSize(1);
        }
    }

    @SqlContractTest
    void aStaleSessionCannotMoveTheAccountWithoutTheEmailChangeProof(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.EMAIL_CODE, true, null, null);
            givenAVerifiedOwner();
            Reauthentication reauthentication = mock(Reauthentication.class);
            doThrow(AuthFailures.reauthenticationRequired()).when(reauthentication)
                .requireForEmailChange(server, current.session(), CredentialProof.NONE, SignInClient.unidentified());

            assertThatThrownBy(() -> service(database, sessions, reauthentication).changeEmail(server, current.session(), NEXT, CODE,
                CredentialProof.NONE, SignInClient.unidentified())).isInstanceOf(ForbiddenException.class);

            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).hasSize(1);
            verify(authService, never()).verifyCode(server, NEXT, AuthCodePurpose.EMAIL_CHANGE, CODE);
            verify(instanceService, never()).changeAdminEmail(NEXT);
        }
    }

    @SqlContractTest
    void aWrongNewAddressCodeLeavesTheApprovalCodeUsableForTheNextAttempt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            SessionService sessions = sessions(database);
            AuthService codes = new AuthService(emailService, AuthRepositories.on(database).authCodes(), new AuthConfiguration(),
                new OneTimeCodeCodec(() -> "secret"), new LoginLockoutNotice(mock(OperatorNotice.class), new AuthConfiguration()),
                new CredentialAttempts(new BucketPool()), database.unitOfWork(), database.clock());
            EmailChangeService service = service(database, sessions, codes, reauthentication(database, codes));
            IssuedSession current = sessions.createSession(server, CURRENT, AuthMethod.EMAIL_CODE, false, null, null);
            when(permissionService.isSuperAdmin(server, CURRENT)).thenReturn(true);
            when(staffProfileService.applyStaffEmailChange(server, CURRENT, NEXT)).thenReturn(Optional.empty());

            service.sendChangeCode(server, CURRENT, NEXT);
            String newAddressCode = sentCode(NEXT);
            CredentialProof approval = new CredentialProof(null, sentCode(CURRENT));
            String wrongCode = "000000".equals(newAddressCode) ? "111111" : "000000";

            assertThatThrownBy(() -> service.changeEmail(server, current.session(), NEXT, wrongCode, approval, SignInClient.unidentified()))
                .hasMessage("Invalid or expired verification code.");
            IssuedSession issued = service.changeEmail(server, current.session(), NEXT, newAddressCode, approval,
                SignInClient.unidentified());

            assertThat(issued.session().getEmail()).isEqualTo(NEXT);
            assertThat(sessions.findAllSessionsForEmail(server, CURRENT)).isEmpty();
        }
    }

    @SqlContractTest
    void aRefusedApprovalCodeSendsNothingToTheNewAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Reauthentication reauthentication = mock(Reauthentication.class);
            when(reauthentication.emailChangeProof(CURRENT)).thenReturn(EmailChangeProof.CURRENT_ADDRESS_CODE);
            doThrow(AuthFailures.tooManyAttempts(Duration.ofMinutes(1))).when(authService).sendEmailChangeApprovalCode(server, CURRENT);

            assertThatThrownBy(() -> service(database, sessions(database), reauthentication).sendChangeCode(server, CURRENT, NEXT))
                .isInstanceOf(TooManyRequestsException.class);

            verify(authService, never()).sendEmailChangeCode(server, NEXT);
        }
    }

    private String sentCode(String address) {
        ArgumentCaptor<String> consoleLine = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(eq(address), any(), consoleLine.capture());
        return consoleLine.getValue().replaceAll("^.*: (\\d+) \\(.*$", "$1");
    }

    private static Reauthentication reauthentication(SqlTestDatabase database, AuthService codes) {
        AuthRepositories repositories = AuthRepositories.on(database);
        CredentialAttempts attempts = new CredentialAttempts(new BucketPool());
        AccountFactors factors = new AccountFactors(repositories.passwords(), repositories.totp(), repositories.credentials(),
            repositories.sessions(), mock(SignInSettingsService.class));
        return new Reauthentication(new PasswordVerification(attempts, repositories.passwords(), mock(PasswordHasher.class)), factors,
            mock(SecondFactorVerifier.class), attempts, codes, database.unitOfWork(), database.clock());
    }

    private void givenAVerifiedOwner() {
        when(permissionService.isSuperAdmin(server, CURRENT)).thenReturn(true);
        when(authService.matchesCode(NEXT, AuthCodePurpose.EMAIL_CHANGE, CODE)).thenReturn(true);
        when(authService.verifyCode(server, NEXT, AuthCodePurpose.EMAIL_CHANGE, CODE)).thenReturn(true);
        when(staffProfileService.applyStaffEmailChange(server, CURRENT, NEXT)).thenReturn(Optional.empty());
    }

    private EmailChangeService service(SqlTestDatabase database, SessionService sessions) {
        return service(database, sessions, mock(Reauthentication.class));
    }

    private EmailChangeService service(SqlTestDatabase database, SessionService sessions, Reauthentication reauthentication) {
        return service(database, sessions, authService, reauthentication);
    }

    private EmailChangeService service(SqlTestDatabase database, SessionService sessions, AuthService codes,
                                       Reauthentication reauthentication) {
        return service(database, sessions, codes, reauthentication, new InstanceProperties(null, null, null, null, null, null));
    }

    private EmailChangeService service(SqlTestDatabase database, SessionService sessions, AuthService codes,
                                       Reauthentication reauthentication, InstanceProperties instanceProperties) {
        AuthRepositories repositories = AuthRepositories.on(database);
        AccountOffboarding offboarding = new AccountOffboarding(repositories.sessions(), repositories.credentials(),
            repositories.challenges(), repositories.authCodes(), repositories.loginTokens(), repositories.linkCodes(),
            repositories.passwords(), repositories.totp(), repositories.resetTokens(), mock(MinecraftAccountAssignments.class),
            database.unitOfWork(), database.clock());
        SignInSettingsService settings = mock(SignInSettingsService.class);
        AccountFactors factors = new AccountFactors(repositories.passwords(), repositories.totp(), repositories.credentials(),
            repositories.sessions(), settings);
        SignInCompletion completion = new SignInCompletion(sessions, mock(AccountAuthorization.class), repositories.passwords(), factors,
            settings, new SecondFactorChallenges(new IdGenerator()), mock(SecondFactorVerifier.class),
            new CredentialAttempts(new BucketPool()), mock(PanelActionAuditor.class), database.unitOfWork());
        audits = CommittedAudits.in(database.unitOfWork());
        return new EmailChangeService(permissionService, codes, staffProfileService, instanceService,
            instanceProperties, offboarding, completion, emailService,
            reauthentication, audits.auditor(), database.unitOfWork());
    }

    private static SessionService sessions(SqlTestDatabase database) {
        SecondFactorPolicy admitAll = mock(SecondFactorPolicy.class);
        when(admitAll.admitsEverywhere(any())).thenReturn(true);
        SignInSettingsService settings = mock(SignInSettingsService.class);
        when(settings.current()).thenReturn(SignInSettings.DEFAULTS);
        return new SessionService(AuthRepositories.on(database).sessions(), admitAll, settings, new AuthConfiguration(), new IdGenerator(),
            database.clock());
    }
}
