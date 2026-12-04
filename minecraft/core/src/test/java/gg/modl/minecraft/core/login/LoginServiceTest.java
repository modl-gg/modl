package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.PlayerLoginResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginServiceTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
    private static final List<SyncResponse.PendingStatWipe> STAT_WIPES = Collections.singletonList(
            new SyncResponse.PendingStatWipe(PLAYER.toString(), "Steve", "punish01"));

    private final LoginService loginService = new LoginService(
            new MapLocaleManager()
                    .put("api_errors.ban_check_failed", "ban check failed")
                    .put("api_errors.connection_failed", "connection failed")
                    .put("api_errors.database_moving", "moving")
                    .put("api_errors.version_mismatch", "version mismatch"),
            null, null, null, null, null);

    @Test
    void panelUnavailableFailsClosed() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new ExecutionException(new PanelUnavailableException("http://x", 503, "down")));
        assertInstanceOf(LoginService.LoginResult.Denied.class, result);
    }

    @Test
    void aLoginDuringADatabaseMoveSaysWhyItWasRefused() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new ExecutionException(new PanelUnavailableException("http://x", 503, "down", "DATABASE_MOVING")));
        assertEquals("moving", ((LoginService.LoginResult.Denied) result).getMessage());
    }

    @Test
    void aDatabaseMoveIsRecognizedThroughNestedFutureWrappers() {
        LoginService.LoginResult result = loginService.handleLoginError(new CompletionException(
                new ExecutionException(new PanelUnavailableException("http://x", 503, "down", "DATABASE_MOVING"))));
        assertEquals("moving", ((LoginService.LoginResult.Denied) result).getMessage());
    }

    @Test
    void wrappedSocketTimeoutFailsClosedViaDefault() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new ExecutionException(new RuntimeException("V3 HTTP request failed",
                        new SocketTimeoutException("Read timed out"))));
        assertInstanceOf(LoginService.LoginResult.Denied.class, result);
    }

    @Test
    void directSocketTimeoutFailsClosedViaInterruptedIoBranch() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new ExecutionException(new SocketTimeoutException("Read timed out")));
        assertInstanceOf(LoginService.LoginResult.Denied.class, result);
    }

    @Test
    void genericFailureFailsClosedViaDefault() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new ExecutionException(new RuntimeException("boom")));
        assertInstanceOf(LoginService.LoginResult.Denied.class, result);
    }

    @Test
    void aLoginRefusedForAVersionMismatchSaysTheVersionsDiffer() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new CompletionException(new ApiClientException(409, "refused", "VERSION_MISMATCH")));
        assertEquals("version mismatch", ((LoginService.LoginResult.Denied) result).getMessage());
    }

    @Test
    void anotherConflictStillReportsTheBanCheckFailure() {
        LoginService.LoginResult result = loginService.handleLoginError(
                new CompletionException(new ApiClientException(409, "conflict", "CONFLICT")));
        assertEquals("ban check failed", ((LoginService.LoginResult.Denied) result).getMessage());
    }

    @Test
    void timeoutExceptionFailsClosed() {
        LoginService.LoginResult result = loginService.handleLoginError(new TimeoutException());
        assertInstanceOf(LoginService.LoginResult.Denied.class, result);
    }

    @Test
    void aStartedStatWipeAsksThePlayerToRelog() {
        SyncService syncService = mock(SyncService.class);
        when(syncService.startStatWipesAtLogin(STAT_WIPES)).thenReturn(true);

        LoginService.LoginResult result = statWipeLogins(syncService).processLoginResponse(loginWithStatWipes(), PLAYER);

        assertEquals("relog", ((LoginService.LoginResult.Denied) result).getMessage());
    }

    @Test
    void aPendingStatWipeThatIsNotStartedAgainLetsThePlayerJoin() {
        SyncService syncService = mock(SyncService.class);
        when(syncService.startStatWipesAtLogin(STAT_WIPES)).thenReturn(false);

        LoginService.LoginResult result = statWipeLogins(syncService).processLoginResponse(loginWithStatWipes(), PLAYER);

        assertInstanceOf(LoginService.LoginResult.Allowed.class, result);
        verify(syncService).startStatWipesAtLogin(STAT_WIPES);
    }

    private static LoginService statWipeLogins(SyncService syncService) {
        return new LoginService(new MapLocaleManager().put("stat_wipe.kick_message", "relog"), syncService,
                null, null, null, null);
    }

    private static PlayerLoginResponse loginWithStatWipes() {
        return new PlayerLoginResponse(Collections.emptyList(), null, STAT_WIPES, 200);
    }
}
