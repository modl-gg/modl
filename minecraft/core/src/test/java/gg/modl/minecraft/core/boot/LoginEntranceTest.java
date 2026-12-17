package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LoginEntranceTest {
    private static final LoginAttempt ATTEMPT =
            new LoginAttempt(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), "modltester", "203.0.113.7", null);

    private final LoginEntrance entrance = new LoginEntrance();
    private final LoginCheck check = mock(LoginCheck.class);

    @Test
    void aClosedEntranceRefusesWithItsMessageAndNeverRunsTheCheck() {
        entrance.attach(check);
        entrance.close(ChatText.literal("modl is starting"));

        LoginVerdict verdict = entrance.admit(ATTEMPT).join();

        assertFalse(verdict.isAdmitted());
        assertEquals("modl is starting", verdict.refusalText().legacyText());
        verify(check, never()).check(any(LoginAttempt.class));
        verify(check).forget(ATTEMPT.getUuid());
    }

    @Test
    void aSkippedLoginForgetsItsEarlierAdmission() {
        entrance.attach(check);

        entrance.skip(ATTEMPT.getUuid());

        verify(check).forget(ATTEMPT.getUuid());
    }

    @Test
    void anEntranceThatWasNeverClosedRefusesWithAMessage() {
        LoginVerdict verdict = entrance.admit(ATTEMPT).join();

        assertFalse(verdict.isAdmitted());
        assertFalse(verdict.refusalText().legacyText().isEmpty());
    }

    @Test
    void anOpenEntranceWithoutACheckFailsClosed() {
        entrance.close(ChatText.literal("modl is not running"));
        entrance.open();

        assertFalse(entrance.admit(ATTEMPT).join().isAdmitted());
    }

    @Test
    void anOpenEntranceRunsTheAttachedCheck() {
        when(check.check(ATTEMPT)).thenReturn(CompletableFuture.completedFuture(LoginVerdict.admitted()));
        entrance.attach(check);
        entrance.open();

        assertTrue(entrance.admit(ATTEMPT).join().isAdmitted());
        verify(check).check(ATTEMPT);
    }

    @Test
    void detachingTheCheckClosesTheEntrance() {
        entrance.attach(check);
        entrance.open();
        entrance.close(ChatText.literal("modl stopped"));

        entrance.detach();
        entrance.open();

        assertFalse(entrance.admit(ATTEMPT).join().isAdmitted());
        verifyNoInteractions(check);
    }

    @Test
    void aFailedCheckIsRefusedWithTheCheckMessageWhileOneIsAttached() {
        when(check.unverifiable()).thenReturn(ChatText.literal("could not be checked"));
        entrance.close(ChatText.literal("modl is starting"));

        assertEquals("modl is starting", entrance.refusalTextAfterFailure().legacyText());
        entrance.attach(check);
        assertEquals("could not be checked", entrance.refusalTextAfterFailure().legacyText());
    }
}
