package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void aBanWithoutFlagsOrReasonIsPermanentAndLeavesTheReasonOut() {
        commands.fromConsole("ban Steve");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertNull(request.getReason());
        assertEquals(Long.valueOf(0), request.getDuration());
        assertEquals(data(false, false, false), request.getData());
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
        assertEquals(data(false, true, true), request.getData());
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

    private static Map<String, Object> data(boolean silent, boolean altBlocking, boolean statWipe) {
        Map<String, Object> data = new HashMap<>();
        data.put("silent", silent);
        data.put("altBlocking", altBlocking);
        data.put(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, statWipe);
        data.put("issuedServer", SERVER);
        return data;
    }
}
