package gg.modl.minecraft.core.command.punishment;

import gg.modl.minecraft.api.PlayerNoteKind;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.CreatePlayerNoteRequest;
import gg.modl.minecraft.core.staff.Permissions;
import gg.modl.minecraft.core.support.FakeCommandActor;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarnCommandTest {
    private final PunishmentCommandFixture commands = new PunishmentCommandFixture("Steve");

    WarnCommandTest() {
        commands.locale
                .put("warn.success", "Warned {target}: {reason}")
                .put("warn.staff_notification", "{issuer} warned {target}: {reason}");
    }

    @Test
    void aWarningIsStoredAsAWarningOfTheStaffMemberAndAnnouncedToStaff() {
        FakeCommandActor staff = commands.fromStaff("warn Steve watch your language", Permissions.PLAYER_WARN);

        assertEquals(1, commands.notes.size());
        CreatePlayerNoteRequest warning = commands.notes.get(0);
        assertEquals(PunishmentCommandFixture.TARGET.toString(), warning.getTargetUuid());
        assertEquals(PlayerNoteKind.WARNING, warning.getKind());
        assertEquals("watch your language", warning.getText());
        assertEquals(PunishmentCommandFixture.STAFF_NAME, warning.getIssuerName());
        assertEquals(ActionIssuer.staff(PunishmentCommandFixture.STAFF_ID), warning.getIssuer());
        assertEquals("Warned Steve: watch your language", staff.lastMessage());
        assertEquals(Collections.singletonList("PanelName warned Steve: watch your language"),
                commands.platform.staffBroadcasts());
    }

    @Test
    void aSilentWarningIsStoredWithoutTheFlagAndIsNotAnnounced() {
        FakeCommandActor console = commands.fromConsole("warn Steve -s spam");

        assertEquals("spam", commands.notes.get(0).getText());
        assertEquals("Warned Steve: spam", console.lastMessage());
        assertTrue(commands.platform.staffBroadcasts().isEmpty());
    }

    @Test
    void aWarningHasNoPublicFlagSoItStaysInTheReason() {
        commands.fromConsole("warn Steve spam -public");

        assertEquals("spam -public", commands.notes.get(0).getText());
        assertEquals(1, commands.platform.staffBroadcasts().size());
    }

    @Test
    void aWarningWithoutAReasonIsRefusedBeforeAnyRequest() {
        assertEquals("Invalid syntax", commands.fromConsole("warn Steve").lastMessage());
        assertEquals("Invalid syntax", commands.fromConsole("warn Steve -s").lastMessage());

        assertTrue(commands.notes.isEmpty());
    }

    @Test
    void staffWithoutTheWarnPermissionAreRefused() {
        commands.fromStaff("warn Steve spam", Permissions.PUNISHMENT_VIEW);

        assertTrue(commands.notes.isEmpty());
    }
}
