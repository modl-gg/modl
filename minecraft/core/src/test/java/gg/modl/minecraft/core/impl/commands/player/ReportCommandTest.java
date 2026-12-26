package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.AsyncCommandExecutor;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.ReportTicket;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ReportCommandTest {
    private final AtomicInteger openedMenus = new AtomicInteger();
    private final AsyncCommandExecutor countingExecutor = new AsyncCommandExecutor(new RecordingPluginLogger()) {
        @Override
        public void execute(Runnable task, Runnable onRejected) {
            openedMenus.incrementAndGet();
        }
    };

    private final PlayerCommandFixture fixture = new PlayerCommandFixture();

    @Test
    void aVisiblePlayerOpensTheReportMenu() {
        run(fixture, PlayerCommandFixture.TARGET_NAME);

        assertEquals(1, openedMenus.get());
        assertEquals(Collections.emptyList(), fixture.actor.messages());
    }

    @Test
    void anOfflineNameAndAVanishedPlayerAnswerAlike() {
        run(fixture, PlayerName.parse("Nobody"));
        fixture.assertAnsweredNotOnline();

        PlayerCommandFixture hidden = new PlayerCommandFixture();
        hidden.vanishTarget();
        run(hidden, PlayerCommandFixture.TARGET_NAME);
        hidden.assertAnsweredNotOnline();

        assertEquals(0, openedMenus.get());
    }

    @Test
    void aReporterInStaffModeReachesAVanishedPlayer() {
        fixture.vanishTarget();
        fixture.enterStaffMode();

        run(fixture, PlayerCommandFixture.TARGET_NAME);

        assertEquals(1, openedMenus.get());
    }

    @Test
    void aPlayerCannotReportThemselves() {
        run(fixture, PlayerCommandFixture.SENDER_NAME);

        assertRefused(fixture, "messages.cannot_report_self");
    }

    @Test
    void aServerWithoutMenusSaysSo() {
        PlayerCommandFixture menuless = new PlayerCommandFixture(new FakePlatform() {
            @Override
            public boolean areMenusAvailable() {
                return false;
            }
        });

        run(menuless, PlayerCommandFixture.TARGET_NAME);

        assertRefused(menuless, "general.gui_unavailable");
    }

    @Test
    void theCooldownOfTheLastReportIsAnsweredFirst() {
        assertNotNull(fixture.tickets.startReport(fixture.sender.getUuid(), text -> { },
                ReportTicket.builder().reporter(fixture.sender).target(fixture.target).build()));

        run(fixture, PlayerName.parse("Nobody"));

        assertRefused(fixture, "messages.ticket_cooldown");
    }

    private void assertRefused(PlayerCommandFixture refused, String key) {
        assertEquals(Collections.singletonList(key), refused.actor.messages());
        assertEquals(0, openedMenus.get());
    }

    private void run(PlayerCommandFixture on, PlayerName target) {
        new ReportCommand(countingExecutor, on.platform, on.httpClient, on.staff.locale, new ChatMessageCache(),
                on.tickets, null, on.targets).report(on.actor, target);
    }
}
