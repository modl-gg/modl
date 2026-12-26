package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.core.support.FakeCommandActor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BanCommandTest {
    @Test
    void theBanNamesTheTargetByItsCurrentUsername() {
        PunishmentCommandFixture commands = new PunishmentCommandFixture(Arrays.asList(
                new Account.Username("OldName", Instant.ofEpochMilli(1_000L)),
                new Account.Username("NewName", Instant.ofEpochMilli(2_000L))));

        FakeCommandActor console = commands.fromConsole("ban NewName");

        assertEquals("Issued ban on NewName, permanent", console.lastMessage());
        assertEquals(Long.valueOf(0), commands.onlyPunishment().getDuration());
    }

    @Test
    void aTimedBanSendsAndConfirmsItsDurationAndCarriesTheReasonOnce() {
        PunishmentCommandFixture commands = new PunishmentCommandFixture("NewName");

        FakeCommandActor console = commands.fromConsole("ban NewName 2d griefing");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals(Long.valueOf(TimeUnit.DAYS.toMillis(2)), request.getDuration());
        assertEquals("griefing", request.getReason());
        assertFalse(request.getData().containsKey("duration"));
        assertFalse(request.getData().containsKey("reason"));
        assertEquals("Issued ban on NewName, 2 days", console.lastMessage());
    }

    @Test
    void aBanOfAnAccountWithoutUsernamesIsSentAndNamesTheUuid() {
        PunishmentCommandFixture commands = new PunishmentCommandFixture(Collections.<Account.Username>emptyList());

        FakeCommandActor console = commands.fromConsole("ban Ghost");

        assertEquals(PunishmentCommandFixture.TARGET.toString(), commands.onlyPunishment().getTargetUuid());
        assertEquals("Issued ban on " + PunishmentCommandFixture.TARGET + ", permanent", console.lastMessage());
    }
}
