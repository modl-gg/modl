package gg.modl.minecraft.core.command.punishment;

import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.staff.Permissions;
import gg.modl.minecraft.core.support.FakeCommandActor;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishCommandTest {
    private static final int CHEATING_ORDINAL = 12, BAD_SKIN_ORDINAL = 13, EVASION_ORDINAL = 14;

    private final PunishmentCommandFixture commands = new PunishmentCommandFixture("Steve");

    PunishCommandTest() {
        commands.locale
                .put("general.punishment_types_not_loaded", "Not loaded")
                .put("general.invalid_punishment_type", "Types: {types}")
                .put("general.no_permission_punishment", "You may not issue {type}")
                .put("punishment_commands.invalid_severity", "Unknown severity")
                .put("validation.permanent_skin_change_error", "{type} has no severity")
                .put("validation.alt_blocking_not_supported", "{type} has no alt blocking")
                .put("validation.stat_wiping_not_supported", "{type} has no stat wipe");
        commands.types.update(Arrays.asList(cheating(), badSkin(), evasion()));
    }

    @Test
    void theReasonIsSentOnlyAsTheReasonAndNotAsAStaffNote() {
        commands.fromConsole("punish Steve Cheating killaura");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals("killaura", request.getReason());
        assertEquals(CHEATING_ORDINAL, request.getTypeOrdinal());
        assertTrue(request.getNotes().isEmpty());
    }

    @Test
    void aSkinRestrictedTypeLeavesTheBlockedIdentityToTheBackend() {
        commands.fromConsole("punish Steve Bad Skin");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertFalse(request.getData().containsKey("blockedSkin"));
        assertFalse(request.getData().containsKey("blockedName"));
    }

    @Test
    void theDataCarriesOnlyTheOptionsOfThePunishment() {
        commands.fromConsole("punish Steve Cheating killaura -s");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertNull(request.getDuration());
        assertEquals(new HashSet<>(Arrays.asList("altBlocking", Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, "silent", "issuedServer")),
                request.getData().keySet());
        assertEquals(true, request.getData().get("silent"));
        assertEquals(false, request.getData().get("altBlocking"));
        assertEquals(false, request.getData().get(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY));
    }

    @Test
    void silenceIsLeftToTheBackendUnlessAFlagChoosesIt() {
        commands.fromConsole("punish Steve Cheating killaura");
        commands.fromConsole("punish Steve Cheating killaura -public");
        commands.fromConsole("punish Steve Cheating killaura -public -s");

        assertFalse(commands.punishments.get(0).getData().containsKey("silent"));
        assertEquals(false, commands.punishments.get(1).getData().get("silent"));
        assertEquals(true, commands.punishments.get(2).getData().get("silent"));
        assertEquals("killaura", commands.punishments.get(1).getReason());
    }

    @Test
    void theOptionsATypeSupportsAndItsSeverityAreSent() {
        commands.fromConsole("punish Steve Evasion -ab -sw -severity aggravated third account");

        PunishmentCreateRequest request = commands.onlyPunishment();
        assertEquals(EVASION_ORDINAL, request.getTypeOrdinal());
        assertEquals(true, request.getData().get("altBlocking"));
        assertEquals(true, request.getData().get(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY));
        assertEquals("severe", request.getSeverity());
        assertEquals("third account", request.getReason());
    }

    @Test
    void anOptionTheTypeDoesNotSupportIsRefusedWithNothingSent() {
        assertEquals("Cheating has no alt blocking", commands.fromConsole("punish Steve Cheating -ab").lastMessage());
        assertEquals("Cheating has no stat wipe", commands.fromConsole("punish Steve Cheating -sw").lastMessage());
        assertEquals("Bad Skin has no severity", commands.fromConsole("punish Steve Bad Skin -severe").lastMessage());

        assertTrue(commands.punishments.isEmpty());
    }

    @Test
    void anUnknownSeverityIsRefusedWithNothingSent() {
        assertEquals("Unknown severity", commands.fromConsole("punish Steve Cheating -severity extreme").lastMessage());

        assertTrue(commands.punishments.isEmpty());
    }

    @Test
    void staffWhoMayIssueOnlyAnotherTypeAreRefusedWithNothingSent() {
        String cheatingOnly = Permissions.PUNISHMENT_APPLY_PREFIX + CHEATING_ORDINAL;

        FakeCommandActor refused = commands.fromStaff("punish Steve Evasion x", cheatingOnly);
        assertEquals("You may not issue Evasion", refused.lastMessage());
        assertTrue(commands.punishments.isEmpty());

        commands.fromStaff("punish Steve Cheating x", cheatingOnly);
        assertEquals(CHEATING_ORDINAL, commands.onlyPunishment().getTypeOrdinal());
    }

    @Test
    void theTypesOfTheLastUpdateAreUsedWithoutAnyOwnCopy() {
        commands.types.update(Collections.emptyList());
        assertEquals("Not loaded", commands.fromConsole("punish Steve Cheating x").lastMessage());

        commands.types.update(Arrays.asList(cheating(), badSkin()));
        commands.fromConsole("punish Steve Cheating x");
        commands.types.update(Collections.singletonList(badSkin()));

        assertEquals("Types: Bad Skin", commands.fromConsole("punish Steve Cheating x").lastMessage());
        assertEquals(CHEATING_ORDINAL, commands.onlyPunishment().getTypeOrdinal());
    }

    private static PunishmentTypeData cheating() {
        return type("Cheating", CHEATING_ORDINAL, null, null);
    }

    private static PunishmentTypeData badSkin() {
        return type("Bad Skin", BAD_SKIN_ORDINAL, null, true);
    }

    private static PunishmentTypeData evasion() {
        return type("Evasion", EVASION_ORDINAL, true, null);
    }

    private static PunishmentTypeData type(String name, int ordinal, @Nullable Boolean supportsOptions,
                                           @Nullable Boolean permanentUntilSkinChange) {
        return new PunishmentTypeData(name, "GAMEPLAY", "", "", null, null, null, supportsOptions, supportsOptions,
                null, permanentUntilSkinChange, null, ordinal, ordinal, true, null, false);
    }
}
