package gg.modl.backend.auth.password;

import static gg.modl.backend.auth.CredentialServices.HASH_PREFIX;
import static gg.modl.backend.auth.CredentialServices.MOD;
import static gg.modl.backend.auth.CredentialServices.OTHER;
import static gg.modl.backend.auth.CredentialServices.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.CredentialServices;
import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.repository.PanelSession;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.signin.CredentialProof;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.UnauthorizedException;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.io.TempDir;

class PasswordChangeServiceContractTest {
    private static final String OLD = "old password";
    private static final String NEW = "a much better password";
    private static final CredentialProof OLD_PASSWORD = new CredentialProof(OLD, null);
    private static final CredentialProof MAILED_CODE = new CredentialProof(null, "111111");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void withoutTheRightCurrentPasswordNothingChanges(DialectTarget target) {
        try (CredentialServices services = withPassword(CredentialServices.start(target, dataDirectory))) {
            AuthSessionData old = services.addSession(MOD, "old", AuthMethod.EMAIL_CODE, false);
            services.clock().advance(Duration.ofMinutes(16));
            AuthSessionData byPassword = services.addSession(MOD, "by-password", AuthMethod.PASSWORD, false);
            services.addLoginToken(MOD);

            assertRefused(() -> change(services, old, CredentialProof.NONE), AuthFailures.REAUTHENTICATION_REQUIRED);
            assertRefused(() -> change(services, byPassword, CredentialProof.NONE), AuthFailures.REAUTHENTICATION_REQUIRED);
            assertRefused(() -> change(services, byPassword, new CredentialProof("wrong password", null)),
                AuthFailures.CURRENT_PASSWORD_INVALID);

            assertThat(services.repositories().passwords().findPasswordHash(MOD)).contains(HASH_PREFIX + OLD);
            assertThat(services.repositories().sessions().findByEmail(MOD, services.clock().instant())).hasSize(2);
            assertThat(services.hasLoginToken(MOD)).isTrue();
            verifyNoInteractions(services.auditor());
        }
    }

    @SqlContractTest
    void theRightCurrentPasswordStoresTheNewOneAndEndsEveryOtherSignIn(DialectTarget target) {
        try (CredentialServices services = withPassword(CredentialServices.start(target, dataDirectory, new RetryInjection()))) {
            AuthSessionData own = services.addSession(MOD, "own", AuthMethod.PASSWORD, false);
            services.addSession(MOD, "second-browser", AuthMethod.PASSWORD, false);
            services.addSession(OTHER, "someone-else", AuthMethod.PASSWORD, false);
            services.addLoginToken(MOD);
            services.addMinecraftLinkCode(MOD);

            change(services, own, OLD_PASSWORD);

            assertThat(services.repositories().passwords().findPasswordHash(MOD)).contains(HASH_PREFIX + NEW);
            assertThat(services.repositories().sessions().findByEmail(MOD, services.clock().instant()))
                .extracting(PanelSession::publicId).containsExactly(own.publicId());
            assertThat(services.repositories().sessions().findByEmail(OTHER, services.clock().instant())).hasSize(1);
            assertThat(services.hasLoginToken(MOD)).isFalse();
            assertThat(services.hasMinecraftLinkCode(MOD)).isFalse();
            verify(services.auditor(), atLeastOnce()).recordStaffAction(services.server(), MOD, "Changed their password");
            verifyNoMoreInteractions(services.auditor());
        }
    }

    @SqlContractTest
    void aFirstPasswordFromAnOldOrALoginLinkSessionNeedsTheAccountProof(DialectTarget target) {
        try (CredentialServices services = CredentialServices.start(target, dataDirectory)) {
            services.addStaff(MOD);
            AuthSessionData old = services.addSession(MOD, "old", AuthMethod.EMAIL_CODE, false);
            services.clock().advance(Duration.ofMinutes(16));
            AuthSessionData byLink = services.addSession(MOD, "by-link", AuthMethod.LOGIN_LINK, false);

            assertRefused(() -> change(services, old, CredentialProof.NONE), AuthFailures.REAUTHENTICATION_REQUIRED);
            assertRefused(() -> change(services, byLink, CredentialProof.NONE), AuthFailures.REAUTHENTICATION_REQUIRED);
            assertThat(services.repositories().passwords().findPasswordHash(MOD)).isEmpty();

            when(services.codes().verifyCode(services.server(), MOD, AuthCodePurpose.SIGN_IN_METHOD_CONFIRMATION, "111111"))
                .thenReturn(true);
            change(services, byLink, MAILED_CODE);

            assertThat(services.repositories().passwords().findPasswordHash(MOD)).contains(HASH_PREFIX + NEW);
            verify(services.auditor()).recordStaffAction(services.server(), MOD, "Set a password");
        }
    }

    @SqlContractTest
    void aPasswordChangedWhileTheNewOneIsHashedIsAConflict(DialectTarget target) {
        try (CredentialServices services = withPassword(CredentialServices.start(target, dataDirectory))) {
            AuthSessionData own = services.addSession(MOD, "own", AuthMethod.PASSWORD, false);
            services.addSession(MOD, "second-browser", AuthMethod.PASSWORD, false);
            doAnswer(call -> {
                services.repositories().passwords().replace(MOD, "changed elsewhere", services.clock().instant());
                return HASH_PREFIX + NEW;
            }).when(services.hasher()).hash(NEW);

            assertThatThrownBy(() -> change(services, own, OLD_PASSWORD)).isInstanceOf(ConflictException.class);

            assertThat(services.repositories().passwords().findPasswordHash(MOD)).contains("changed elsewhere");
            assertThat(services.repositories().sessions().findByEmail(MOD, services.clock().instant())).hasSize(2);
            verifyNoInteractions(services.auditor());
        }
    }

    @SqlContractTest
    void aRemovedStaffMemberCannotSetAPassword(DialectTarget target) {
        try (CredentialServices services = CredentialServices.start(target, dataDirectory)) {
            Staff mod = services.addStaff(MOD);
            AuthSessionData session = services.addSession(MOD, "own", AuthMethod.EMAIL_CODE, false);
            services.removeStaff(mod);

            assertThatThrownBy(() -> change(services, session, CredentialProof.NONE)).isInstanceOf(UnauthorizedException.class);

            assertThat(services.repositories().passwords().findPasswordHash(MOD)).isEmpty();
            verifyNoInteractions(services.auditor());
        }
    }

    private static CredentialServices withPassword(CredentialServices services) {
        services.addStaff(MOD);
        services.addPassword(MOD);
        when(services.hasher().matches(OLD, HASH_PREFIX + OLD)).thenReturn(true);
        return services;
    }

    private static void change(CredentialServices services, AuthSessionData session, CredentialProof proof) {
        services.passwordChange().setOwnPassword(services.server(), session, NEW, proof, SignInClient.unidentified());
    }
}
