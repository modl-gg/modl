package gg.modl.minecraft.modded.login;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginBudget;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EntranceGateTest {
    private static final UUID PLAYER = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");
    private static final LoginAttempt ATTEMPT = new LoginAttempt(PLAYER, "modltester", "203.0.113.7", null);

    private final LoginEntrance entrance = mock(LoginEntrance.class);
    private final AtomicLong clock = new AtomicLong();
    private final EntranceGate<Object> gate =
            new EntranceGate<>(entrance, PluginLogger.fromJul(Logger.getLogger("test")), clock::get);
    private final Object connection = new Object();

    @Test
    void waitsWithoutBlockingUntilTheVerdictArrivesAndAsksOnlyOnce() {
        CompletableFuture<LoginVerdict> verdict = new CompletableFuture<>();
        when(entrance.admit(any())).thenReturn(verdict);
        AtomicInteger built = new AtomicInteger();

        assertSame(LoginStep.waiting(), gate.step(connection, () -> count(built)));
        assertSame(LoginStep.waiting(), gate.step(connection, () -> count(built)));
        verdict.complete(LoginVerdict.admitted());
        LoginStep step = gate.step(connection, () -> count(built));

        assertTrue(step.proceeds());
        assertNull(step.refusal());
        assertEquals(1, built.get());
        verify(entrance, times(1)).admit(ATTEMPT);
    }

    @Test
    void refusesWithTheVerdictMessage() {
        when(entrance.admit(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.refused(ChatText.fromLegacy("You are banned"))));

        LoginStep step = gate.step(connection, () -> ATTEMPT);

        assertFalse(step.proceeds());
        assertEquals(ChatText.fromLegacy("You are banned"), step.refusal());
    }

    @Test
    void refusesWithTheFailureMessageWhenTheCheckFails() {
        CompletableFuture<LoginVerdict> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("backend down"));
        when(entrance.admit(any())).thenReturn(failed);
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.fromLegacy("could not be checked"));

        assertEquals(ChatText.fromLegacy("could not be checked"), gate.step(connection, () -> ATTEMPT).refusal());
    }

    @Test
    void refusesWhenTheCheckOutlivesTheLoginBudget() {
        when(entrance.admit(any())).thenReturn(new CompletableFuture<>());
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.fromLegacy("could not be checked"));

        assertSame(LoginStep.waiting(), gate.step(connection, () -> ATTEMPT));
        clock.addAndGet(TimeUnit.SECONDS.toNanos(LoginBudget.SECONDS + EntranceGate.RESULT_MARGIN_SECONDS) - 1);
        assertSame(LoginStep.waiting(), gate.step(connection, () -> ATTEMPT));
        clock.addAndGet(1);

        assertEquals(ChatText.fromLegacy("could not be checked"), gate.step(connection, () -> ATTEMPT).refusal());
    }

    @Test
    void aSkippedLoginNeverAsksTheBackendAndForgetsThePlayer() {
        gate.skip(connection, PLAYER);

        verify(entrance, never()).admit(any());
        verify(entrance).skip(PLAYER);
    }

    @Test
    void aSettledLoginStartsOverForTheNextAttemptOnTheSameConnection() {
        when(entrance.admit(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.admitted()));

        gate.step(connection, () -> ATTEMPT);
        gate.step(connection, () -> ATTEMPT);

        verify(entrance, times(2)).admit(ATTEMPT);
    }

    private static LoginAttempt count(AtomicInteger built) {
        built.incrementAndGet();
        return ATTEMPT;
    }
}
