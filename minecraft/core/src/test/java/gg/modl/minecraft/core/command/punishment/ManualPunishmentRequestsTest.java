package gg.modl.minecraft.core.command.punishment;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.core.staff.Permissions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class ManualPunishmentRequestsTest {
    private static final String SERVER = "survival";

    private final PunishmentCommandFixture commands = new PunishmentCommandFixture("Steve");

    ManualPunishmentRequestsTest() {
        commands.platform.withServerName(SERVER);
    }

    @Test
    void aBanCarriesItsDurationItsReasonAndEveryFlag() {
        commands.fromConsole("ban Steve 2d -ab -sw -s killaura again");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals(PunishmentTypeClassifier.ORDINAL_BAN, request.getTypeOrdinal());
        assertEquals(PunishmentCommandFixture.TARGET.toString(), request.getTargetUuid());
        assertEquals("killaura again", request.getReason());
        assertEquals(Long.valueOf(TimeUnit.DAYS.toMillis(2)), request.getDuration());
        assertEquals(data(true, true, true), request.getData());
    }

    @Test
    void aBanWithoutFlagsOrReasonIsPermanentAndLeavesTheReasonAndSilenceOut() {
        commands.fromConsole("ban Steve");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertNull(request.getReason());
        assertEquals(Long.valueOf(0), request.getDuration());
        assertEquals(data(null, false, false), request.getData());
    }

    @Test
    void aMuteHasNoAltBlockingSoTheFlagStaysInTheReason() {
        commands.fromConsole("mute Steve 1h -ab -s spam");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals(PunishmentTypeClassifier.ORDINAL_MUTE, request.getTypeOrdinal());
        assertEquals("-ab spam", request.getReason());
        assertEquals(Long.valueOf(TimeUnit.HOURS.toMillis(1)), request.getDuration());
        Map<String, Object> expected = new HashMap<>();
        expected.put("silent", true);
        expected.put("issuedServer", SERVER);
        assertEquals(expected, request.getData());
    }

    @Test
    void aBlacklistHasNoLengthSoADurationStaysInTheReason() {
        commands.fromConsole("blacklist Steve 2d -ab -sw evading");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals(PunishmentTypeClassifier.ORDINAL_BLACKLIST, request.getTypeOrdinal());
        assertEquals("2d evading", request.getReason());
        assertEquals(Long.valueOf(0), request.getDuration());
        assertEquals(data(null, true, true), request.getData());
    }

    @Test
    void everyCommandLeavesSilenceToTheBackendUnlessAFlagChoosesIt() {
        commands.platform.register(new AbstractPlayer(PunishmentCommandFixture.TARGET, "Steve", true));

        for (String command : Arrays.asList("ban", "mute", "kick", "blacklist")) {
            assertFalse(issue(command + " Steve spam").getData().containsKey("silent"), command);
            assertEquals(true, issue(command + " Steve spam -s").getData().get("silent"), command);
            assertEquals(false, issue(command + " Steve spam -public").getData().get("silent"), command);
            assertEquals(true, issue(command + " Steve spam -s -public").getData().get("silent"), command);
            assertEquals("spam", commands.onlyPunishment().getReason(), command);
        }
    }

    @Test
    void theIssuerIsTheStaffMemberWhoTypedTheCommand() {
        commands.fromStaff("ban Steve x", Permissions.PUNISHMENT_APPLY_MANUAL_BAN);
        commands.fromStaff("mute Steve x", Permissions.PUNISHMENT_APPLY_MANUAL_MUTE);
        commands.fromStaff("blacklist Steve x", Permissions.PUNISHMENT_APPLY_BLACKLIST);

        assertEquals(3, commands.punishments.size());
        for (PunishmentCreateRequest request : commands.punishments) {
            assertEquals(PunishmentCommandFixture.STAFF_NAME, request.getIssuerName());
            assertEquals(ActionIssuer.staff(PunishmentCommandFixture.STAFF_ID), request.getIssuer());
        }
    }

    @Test
    void theConsoleIsNamedAsTheIssuerOfItsOwnPunishment() {
        commands.fromConsole("mute Steve x");

        assertEquals(ActionIssuer.console(), commands.onlyPunishment().getIssuer());
    }

    private PunishmentCreateRequest issue(String command) {
        commands.punishments.clear();
        commands.fromConsole(command);
        return commands.onlyPunishment();
    }

    private static Map<String, Object> data(@Nullable Boolean silent, boolean altBlocking, boolean statWipe) {
        Map<String, Object> data = new HashMap<>();
        if (silent != null) data.put("silent", silent);
        data.put("altBlocking", altBlocking);
        data.put(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, statWipe);
        data.put("issuedServer", SERVER);
        return data;
    }
}
