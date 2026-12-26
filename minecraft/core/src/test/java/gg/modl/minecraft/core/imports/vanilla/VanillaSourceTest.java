package gg.modl.minecraft.core.imports.vanilla;

import gg.modl.minecraft.core.imports.source.PunishmentKind;
import gg.modl.minecraft.core.imports.source.PunishmentScope;
import gg.modl.minecraft.core.imports.source.SourceInventory;
import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import gg.modl.minecraft.core.imports.source.SourceReader;
import gg.modl.minecraft.core.imports.sql.SourceFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static gg.modl.minecraft.core.imports.sql.SourceFixtures.ALICE;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.BOB;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.DAY;
import static gg.modl.minecraft.core.imports.sql.SourceFixtures.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaSourceTest {
    private static final String CAROL = "55555555-5555-4555-8555-555555555555";

    private static final String DAVE = "66666666-6666-4666-8666-666666666666";
    private static final String ERIN = "77777777-7777-4777-8777-777777777777";

    @TempDir
    Path root;

    @BeforeEach
    void writeFiles() throws Exception {
        SourceFixtures.write(root.resolve("banned-players.json"), "[\n"
                + "  {\"uuid\": \"" + ALICE + "\", \"name\": \"Alice\", \"created\": \"2026-05-29 00:00:00 +0000\","
                + " \"source\": \"Server\", \"expires\": \"forever\", \"reason\": \"Banned by an operator.\"},\n"
                + "  {\"uuid\": \"" + BOB + "\", \"name\": \"Bob\", \"created\": \"2026-05-20 00:00:00 +0200\","
                + " \"source\": \"§cMod\", \"expires\": \"2026-05-21 00:00:00 +0200\", \"reason\": \"Spam\"},\n"
                + "  {\"name\": \"Nobody\", \"created\": \"2026-05-20 00:00:00 +0000\", \"source\": \"(Unknown)\", \"expires\": \"forever\"}\n"
                + "]\n");
        SourceFixtures.write(root.resolve("banned-ips.json"), """
                [
                  {"ip": "198.51.100.7", "created": "2026-05-30 00:00:00 +0000", "source": "Rcon", "expires": "forever", "reason": "Alts"},
                  {"ip": "203.0.113.9", "created": "2026-05-30 00:00:00 +0000", "source": "Server", "expires": "forever"}
                ]
                """);
        Path users = root.resolve("plugins").resolve("Essentials").resolve("userdata");
        SourceFixtures.write(users.resolve(ALICE + ".yml"), "last-account-name: Alice\nip-address: 198.51.100.7\n"
                + "timestamps:\n  login: " + (NOW - DAY) + "\n  logout: " + (NOW - DAY) + "\n");
        SourceFixtures.write(users.resolve(CAROL + ".yml"), "lastAccountName: Carol\nipAddress: 198.51.100.8\nmuted: true\n"
                + "muteReason: Caps\ntimestamps:\n  login: " + (NOW - 400 * DAY) + "\n  mute: " + (NOW + DAY) + "\n");
        SourceFixtures.write(users.resolve(BOB + ".yml"), "muted: true\nmute-reason: Old\ntimestamps:\n  mute: " + (NOW - DAY) + "\n");
    }

    private VanillaSource source() {
        return new VanillaSource(SourceFixtures.context(root));
    }

    @Test
    void banListsAndEssentialsMutesAreCounted() throws Exception {
        try (SourceReader reader = source().open()) {
            SourceInventory inventory = reader.inventory();

            assertTrue(source().isPresent());
            assertEquals(5, inventory.getBans());
            assertEquals(1, inventory.getMutes());
            assertEquals(2, inventory.getIpWide());
            assertEquals(2, inventory.getWithoutAccount());
            assertEquals(3, inventory.getPlayers());
            assertEquals(1, reader.historyEntriesBefore(NOW - 365 * DAY));
        }
    }

    @Test
    void entriesKeepTheirDatesSourcesAndExpiry() throws Exception {
        try (SourceReader reader = source().open()) {
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);

            SourcePunishment alice = byReason(players.get(ALICE), "Banned by an operator.");
            assertTrue(alice.isInForce());
            assertEquals("Console", alice.getIssuerName());
            assertEquals(0, alice.getDuration());
            SourcePunishment bob = byReason(players.get(BOB), "Spam");
            assertFalse(bob.isInForce());
            assertEquals("Mod", bob.getIssuerName());
            assertEquals(DAY, bob.getDuration());
            SourcePunishment alts = byReason(players.get(ALICE), "Alts");
            assertEquals(PunishmentScope.IP_WIDE, alts.getScope());
            assertTrue(alts.isAttributedByAddress());
            assertFalse(alts.blocksAltsWhenWidened());
        }
    }

    @Test
    void anEssentialsMuteRunsUntilItsTimeoutAndUserDataBecomesHistory() throws Exception {
        try (SourceReader reader = source().open()) {
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);
            SourcePlayer carol = players.get(CAROL);

            SourcePunishment mute = carol.getPunishments().get(0);
            assertEquals(PunishmentKind.MUTE, mute.getKind());
            assertEquals("Caps", mute.getReason());
            assertNull(mute.getIssuerName());
            assertEquals(DAY, mute.getDuration());
            assertEquals("Carol", carol.getUsernames().get(0).getName());
            assertEquals("198.51.100.8", carol.getAddresses().get(0).getIp());
            assertTrue(players.get(BOB).getPunishments().stream().noneMatch(punishment -> punishment.getReason().equals("Old")));
        }
    }

    @Test
    void aBanWithoutASourceKeepsItsIssuerUnknown() throws Exception {
        SourceFixtures.write(root.resolve("banned-players.json"), "[\n"
                + "  {\"uuid\": \"" + ALICE + "\", \"name\": \"Alice\", \"created\": \"2026-05-29 00:00:00 +0000\","
                + " \"source\": \"§7\", \"expires\": \"forever\", \"reason\": \"Unsigned\"}\n"
                + "]\n");
        try (SourceReader reader = source().open()) {
            assertNull(byReason(SourceFixtures.players(reader).get(ALICE), "Unsigned").getIssuerName());
        }
    }

    @Test
    void aMuteWithAnUnreadableEndIsLeftOutAndCountedInsteadOfBecomingPermanent() throws Exception {
        Path carol = root.resolve("plugins").resolve("Essentials").resolve("userdata").resolve(CAROL + ".yml");
        SourceFixtures.write(carol, "last-account-name: Carol\nmuted: true\ntimestamps:\n  mute: tomorrow\n");
        try (SourceReader reader = source().open()) {
            SourceInventory inventory = reader.inventory();
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);

            assertEquals(1, inventory.getMutes());
            assertEquals(1, inventory.getUnreadableEnd());
            assertTrue(players.get(CAROL).getPunishments().isEmpty());
        }
    }

    @Test
    void aBanWithAnUnreadableEndIsLeftOutAndCountedInsteadOfBecomingPermanent() throws Exception {
        SourceFixtures.write(root.resolve("banned-players.json"), "["
                + bannedUntil(ALICE, "\"tomorrow\"") + "," + bannedUntil(BOB, "{}") + "," + bannedUntil(CAROL, "null") + ","
                + bannedUntil(DAVE, "\"Forever\"") + "," + bannedUntil(ERIN, "\"2026-07-01 00:00:00 +0000\"") + "]");
        SourceFixtures.write(root.resolve("banned-ips.json"), """
                [{"ip": "198.51.100.7", "created": "2026-05-30 00:00:00 +0000", "expires": "31.12.2026"}]
                """);
        try (SourceReader reader = source().open()) {
            SourceInventory inventory = reader.inventory();
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);

            assertEquals(6, inventory.getBans());
            assertEquals(3, inventory.getUnreadableEnd());
            assertEquals(0, inventory.getWithoutAccount());
            assertEquals(3, inventory.leftOut());
            assertTrue(players.get(ALICE).getPunishments().isEmpty());
            assertFalse(players.containsKey(BOB));
            assertEquals(0, onlyBan(players.get(CAROL)).getDuration());
            assertEquals(0, onlyBan(players.get(DAVE)).getDuration());
            assertEquals(33 * DAY, onlyBan(players.get(ERIN)).getDuration());
        }
    }

    private static String bannedUntil(String uuid, String expires) {
        return "{\"uuid\": \"" + uuid + "\", \"created\": \"2026-05-29 00:00:00 +0000\", \"expires\": " + expires + "}";
    }

    private static SourcePunishment onlyBan(SourcePlayer player) {
        List<SourcePunishment> bans = player.getPunishments().stream()
                .filter(punishment -> punishment.getKind() == PunishmentKind.BAN).toList();
        assertEquals(1, bans.size());
        return bans.get(0);
    }

    @Test
    void aPlayerWhoIsOnlyBannedKeepsTheNameOfTheBanList() throws Exception {
        SourceFixtures.write(root.resolve("banned-players.json"), "[" + bannedAs(DAVE, "Dave") + "," + bannedAs(ERIN, "not a name!")
                + "," + bannedAs(ALICE, "OldAlice") + "," + bannedAs(BOB, "Bob") + "]");
        SourceFixtures.write(root.resolve("usercache.json"), "[{\"uuid\": \"" + ERIN + "\", \"name\": \"Erin\"},"
                + "{\"uuid\": \"" + DAVE + "\", \"name\": \"NewerDave\"}]");
        long banned = Instant.parse("2026-05-29T00:00:00Z").toEpochMilli();

        try (SourceReader reader = source().open()) {
            Map<String, SourcePlayer> players = SourceFixtures.players(reader);

            assertEquals(List.of(new SourcePlayer.Username("Dave", banned, banned)), players.get(DAVE).getUsernames());
            assertEquals(List.of(new SourcePlayer.Username("Erin", banned, banned)), players.get(ERIN).getUsernames());
            assertEquals(List.of(new SourcePlayer.Username("Bob", banned, banned)), players.get(BOB).getUsernames());
            assertEquals(List.of(new SourcePlayer.Username("Alice", NOW - DAY, NOW - DAY)), players.get(ALICE).getUsernames());
            assertEquals(1, reader.historyEntriesBefore(NOW - 365 * DAY));
        }
    }

    @Test
    void anInvalidNameWithoutAKnownOneIsLeftOut() throws Exception {
        SourceFixtures.write(root.resolve("banned-players.json"), "[" + bannedAs(ERIN, "not a name!") + "]");

        try (SourceReader reader = source().open()) {
            assertTrue(SourceFixtures.players(reader).get(ERIN).getUsernames().isEmpty());
        }
    }

    private static String bannedAs(String uuid, String name) {
        return "{\"uuid\": \"" + uuid + "\", \"name\": \"" + name + "\", \"created\": \"2026-05-29 00:00:00 +0000\","
                + " \"source\": \"Server\", \"expires\": \"forever\"}";
    }

    private static SourcePunishment byReason(SourcePlayer player, String reason) {
        return player.getPunishments().stream().filter(punishment -> punishment.getReason().equals(reason)).findFirst()
                .orElseThrow(() -> new AssertionError("No punishment " + reason + " in " + player.getPunishments()));
    }
}
