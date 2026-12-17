package gg.modl.minecraft.modded.login;

import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginGateTest {
    private final Object connection = new Object();

    @Test
    void anAdmittingGateLetsEveryLoginProceedWithoutACheck() {
        LoginStep step = LoginGate.admitting().step(connection, LoginGateTest::neverAsked);

        assertTrue(step.proceeds());
    }

    @Test
    void aRefusingGateRefusesEveryLoginWithItsMessage() {
        LoginGate<Object> gate = LoginGate.refusing(ChatText.fromLegacy("modl is not ready yet."));
        gate.skip(connection, UUID.randomUUID());

        LoginStep step = gate.step(connection, LoginGateTest::neverAsked);

        assertFalse(step.proceeds());
        assertEquals(ChatText.fromLegacy("modl is not ready yet."), step.refusal());
    }

    private static LoginAttempt neverAsked() {
        throw new AssertionError("the gate built a login attempt");
    }
}
