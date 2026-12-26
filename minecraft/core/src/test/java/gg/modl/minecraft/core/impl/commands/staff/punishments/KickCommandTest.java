package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.util.ApiFailures;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KickCommandTest {
    private static final String TARGET_NAME = "Wanderer";
    private static final String NOT_ONLINE = "That player is not online.";

    private final PunishmentCommandFixture commands = new PunishmentCommandFixture(TARGET_NAME);

    KickCommandTest() {
        commands.locale.put(ApiFailures.PLAYER_NOT_ONLINE_KEY, NOT_ONLINE);
    }

    @Test
    void aKickOfAPlayerWhoIsNotOnlineIsRefusedWithoutReachingThePanel() {
        FakeCommandActor console = commands.fromConsole("kick " + TARGET_NAME + " x");

        assertTrue(commands.punishments.isEmpty());
        assertEquals(Collections.singletonList(NOT_ONLINE), console.messages());
    }

    @Test
    void aKickOfAnOnlinePlayerIsSentForThatPlayer() {
        targetIsOnline();

        FakeCommandActor console = commands.fromConsole("kick " + TARGET_NAME + " x");

        assertEquals(PunishmentCommandFixture.TARGET.toString(), commands.onlyPunishment().getTargetUuid());
        assertEquals("Issued kick on " + TARGET_NAME, console.lastMessage());
    }

    @Test
    void aPanelRefusalBecauseThePlayerLeftSaysThePlayerIsNotOnline() {
        targetIsOnline();
        commands.refusal = new ApiClientException(409, "This player is not online", ApiFailures.PUNISHMENT_TARGET_OFFLINE);

        FakeCommandActor console = commands.fromConsole("kick " + TARGET_NAME + " x");

        assertEquals(1, commands.punishments.size());
        assertEquals(NOT_ONLINE, console.lastMessage());
    }

    private void targetIsOnline() {
        commands.platform.register(new AbstractPlayer(PunishmentCommandFixture.TARGET, TARGET_NAME, true));
    }
}
