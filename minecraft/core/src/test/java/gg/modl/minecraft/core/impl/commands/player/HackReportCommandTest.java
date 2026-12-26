package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.HackReportActions;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HackReportCommandTest {
    private final PlayerCommandFixture fixture = new PlayerCommandFixture();

    @Test
    void aReportNamesThePlayerAndTheDetails() {
        run(fixture, PlayerCommandFixture.TARGET_NAME, "fly hacks");

        assertEquals(1, fixture.filedTickets.size());
        assertEquals(fixture.target.getUuid().toString(), fixture.filedTickets.get(0).getReportedPlayerUuid());
        assertEquals("Details: fly hacks", fixture.filedTickets.get(0).getDescription());
    }

    @Test
    void anOfflineNameAndAVanishedPlayerAnswerAlike() {
        run(fixture, PlayerName.parse("Nobody"), null);
        fixture.assertAnsweredNotOnline();

        PlayerCommandFixture hidden = new PlayerCommandFixture();
        hidden.vanishTarget();
        run(hidden, PlayerCommandFixture.TARGET_NAME, null);
        hidden.assertAnsweredNotOnline();
    }

    @Test
    void aReporterInStaffModeReachesAVanishedPlayer() {
        fixture.vanishTarget();
        fixture.enterStaffMode();

        run(fixture, PlayerCommandFixture.TARGET_NAME, null);

        assertEquals(1, fixture.filedTickets.size());
    }

    @Test
    void aPlayerCannotReportThemselves() {
        run(fixture, PlayerCommandFixture.SENDER_NAME, null);

        assertEquals(Collections.singletonList("messages.cannot_report_self"), fixture.actor.messages());
        assertEquals(Collections.emptyList(), fixture.filedTickets);
    }

    private static void run(PlayerCommandFixture on, PlayerName target, String details) {
        HackReportActions actions = new HackReportActions(on.staff.context, on.tickets, () -> null, TestPluginServices.EVIDENCE);
        new HackReportCommand(actions, on.targets).report(on.actor, target, details);
    }
}
