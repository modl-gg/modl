package gg.modl.minecraft.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountTest {
    @Test
    void theCurrentUsernameIsTheLastOneSeen() {
        Account account = withUsernames(Arrays.asList(
                new Account.Username("OldName", Instant.ofEpochMilli(1_000L)),
                new Account.Username("MiddleName", Instant.ofEpochMilli(2_000L)),
                new Account.Username("NewName", Instant.ofEpochMilli(3_000L))));

        assertEquals("NewName", account.currentUsername());
        assertEquals("NewName", account.currentUsernameOr("fallback"));
    }

    @Test
    void anAccountWithoutUsernamesHasNoCurrentUsername() {
        Account empty = withUsernames(Collections.emptyList());
        Account missing = withUsernames(null);

        assertNull(empty.currentUsername());
        assertNull(missing.currentUsername());
        assertEquals("fallback", empty.currentUsernameOr("fallback"));
        assertEquals("fallback", missing.currentUsernameOr("fallback"));
    }

    @Test
    void theStandingFollowsTheTypeOrdinalOfActivePunishments() {
        Account account = withPunishments(Arrays.asList(
                punishment("Mute", PunishmentTypeClassifier.ORDINAL_BAN, true),
                punishment("Ban", PunishmentTypeClassifier.ORDINAL_MUTE, false)));

        assertTrue(account.hasActiveBan());
        assertFalse(account.hasActiveMute());
    }

    @Test
    void theStandingFollowsTheCategoryAPunishmentWasGiven() {
        Punishment storedMute = active(PunishmentTypeClassifier.ORDINAL_BAN).category(EnforcementCategory.MUTE).build();

        Account account = withPunishments(Collections.singletonList(storedMute));

        assertFalse(account.hasActiveBan());
        assertTrue(account.hasActiveMute());
    }

    private static Punishment.PunishmentBuilder active(int ordinal) {
        return Punishment.builder().id("P").typeOrdinal(ordinal).started(Instant.ofEpochMilli(1_000L))
                .dataMap(Collections.singletonMap("active", (Object) true));
    }

    @Test
    void anAccountWithoutPunishmentsHasNoStanding() {
        Account account = withPunishments(null);

        assertFalse(account.hasActiveBan());
        assertFalse(account.hasActiveMute());
    }

    private static Account withUsernames(List<Account.Username> usernames) {
        return new Account("id", UUID.randomUUID(), usernames, null, null, null, null);
    }

    private static Account withPunishments(List<Punishment> punishments) {
        return new Account("id", UUID.randomUUID(), null, null, null, punishments, null);
    }

    private static Punishment punishment(String typeName, int ordinal, boolean active) {
        Map<String, Object> data = new HashMap<>();
        data.put(Punishment.DATA_KEY_TYPE_NAME, typeName);
        data.put("active", active);
        return Punishment.builder().id("P").typeOrdinal(ordinal).started(Instant.ofEpochMilli(1_000L))
                .dataMap(data).build();
    }
}
