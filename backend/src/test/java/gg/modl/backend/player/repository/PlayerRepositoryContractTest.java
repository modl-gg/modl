package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_LINKS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTIFICATIONS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_USERNAMES;
import static gg.modl.backend.player.repository.PlayerFixtures.NOW;
import static gg.modl.backend.player.repository.PlayerFixtures.login;
import static gg.modl.backend.player.repository.PlayerFixtures.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.database.jooq.tables.records.IpLookupsRecord;
import gg.modl.backend.database.jooq.tables.records.PlayerIpsRecord;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.player.address.AddressSharers;
import gg.modl.backend.player.address.IpGeo;
import gg.modl.backend.player.address.IpHistoryKey;
import gg.modl.backend.player.address.IpPruneBatch;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class PlayerRepositoryContractTest {
    private static final String IP = "203.0.113.7";
    private static final long DAY_MILLIS = Duration.ofDays(1).toMillis();
    private static final int CONCURRENT_APPENDS = 8;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theFirstLoginCreatesThePlayerWithItsNameAndAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();

            LoginRecord record = players.recordLogin(new LoginUpdate(uuid("Steve").toString(), "Steve", IP, null, "hub", "skin", NOW, Presence.OPEN));

            assertThat(record.created()).isTrue();
            PlayersRecord stored = header(database, record.playerId());
            assertThat(stored.getMinecraftUuid()).isEqualTo(uuid("Steve").toString());
            assertThat(stored.getUsernameLower()).isEqualTo("steve");
            assertThat(stored.getIsOnline()).isTrue();
            assertThat(stored.getFirstJoinAt()).isEqualTo(NOW);
            assertThat(stored.getLastLoginAt()).isEqualTo(NOW);
            assertThat(stored.getLastServerName()).isEqualTo("hub");
            assertThat(stored.getLastSkinHash()).isEqualTo("skin");
            assertThat(database.dsl().fetchCount(PLAYER_USERNAMES)).isEqualTo(1);
            assertThat(address(database, record.playerId(), IP).getLoginCount()).isEqualTo(1L);
        }
    }

    @SqlContractTest
    void aRefusedLoginIsWithdrawnWithoutPlaytime(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, null, NOW);

            assertThat(players.withdrawRefusedLogin(id, NOW)).isTrue();

            PlayersRecord stored = header(database, id);
            assertThat(stored.getIsOnline()).isFalse();
            assertThat(stored.getLastLogoutAt()).isEqualTo(NOW);
            assertThat(stored.getTotalPlaytimeSeconds()).isZero();
        }
    }

    @SqlContractTest
    void withdrawingAnOlderRefusedLoginLeavesANewerSessionOpen(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, null, NOW);
            login(players, "Steve", IP, null, NOW.plusSeconds(5));

            assertThat(players.withdrawRefusedLogin(id, NOW)).isFalse();

            PlayersRecord stored = header(database, id);
            assertThat(stored.getIsOnline()).isTrue();
            assertThat(stored.getLastLoginAt()).isEqualTo(NOW.plusSeconds(5));
        }
    }

    @SqlContractTest
    void aRepeatedLoginAdvancesLastSeenAndCountAndKeepsTheFirstSighting(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, new IpGeo("US", "Virginia", "AS1", true, false), NOW);
            Instant later = NOW.plus(Duration.ofHours(5));

            LoginRecord record = players.recordLogin(new LoginUpdate(uuid("Steve").toString(), "Steve", IP, null, null, null, later, Presence.OPEN));

            assertThat(record.created()).isFalse();
            PlayerIpsRecord stored = address(database, id, IP);
            assertThat(stored.getFirstSeenAt()).isEqualTo(NOW);
            assertThat(stored.getLastSeenAt()).isEqualTo(later);
            assertThat(stored.getLoginCount()).isEqualTo(2L);
            assertThat(stored.getIsProxy()).isTrue();
            assertThat(stored.getCountry()).isEqualTo("US");
            assertThat(header(database, id).getFirstJoinAt()).isEqualTo(NOW);
        }
    }

    @SqlContractTest
    void aLoginKeepsTheSkinAndServerThatItDoesNotReport(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = players.recordLogin(new LoginUpdate(uuid("Steve").toString(), "Steve", null, null, "hub", "skin", NOW, Presence.OPEN)).playerId();

            login(players, "Steve", null, NOW.plusSeconds(1));

            assertThat(header(database, id).getLastServerName()).isEqualTo("hub");
            assertThat(header(database, id).getLastSkinHash()).isEqualTo("skin");
            assertThat(database.dsl().fetchCount(PLAYER_IPS)).isZero();
        }
    }

    @SqlContractTest
    void aLoginNeverFailsOnAnOverlongDisplayValue(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            int nameLimit = TextLimits.limit(PLAYERS.USERNAME);
            String longName = "😀".repeat(nameLimit + 20);
            IpGeo longGeo = new IpGeo("c".repeat(500), "r".repeat(500), "a".repeat(500), false, false);

            String id = players.recordLogin(new LoginUpdate(uuid("long").toString(), longName, IP, longGeo,
                "s".repeat(500), "k".repeat(500), NOW, Presence.OPEN)).playerId();
            players.recordLogin(new LoginUpdate(uuid("long").toString(), longName, IP, null, null, null, NOW.plusSeconds(1), Presence.OPEN));

            PlayersRecord stored = header(database, id);
            assertThat(stored.getUsername()).isEqualTo("😀".repeat(nameLimit));
            assertThat(database.dsl().fetchCount(PLAYER_USERNAMES, PLAYER_USERNAMES.PLAYER_ID.eq(id))).isEqualTo(1);
            assertThat(stored.getLastServerName()).hasSize(TextLimits.limit(PLAYERS.LAST_SERVER_NAME));
            assertThat(stored.getLastSkinHash()).hasSize(TextLimits.limit(PLAYERS.LAST_SKIN_HASH));
            assertThat(address(database, id, IP).getCountry()).hasSize(TextLimits.limit(PLAYER_IPS.COUNTRY));
            assertThat(database.dsl().fetchCount(PLAYER_USERNAMES)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aLoginWithAnAddressTooLongToStoreStillSucceedsWithoutRecordingIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();

            LoginRecord record = players.recordLogin(
                new LoginUpdate(uuid("Steve").toString(), "Steve", "x".repeat(80), null, null, null, NOW, Presence.OPEN));

            assertThat(record.created()).isTrue();
            assertThat(database.dsl().fetchCount(PLAYER_IPS)).isZero();
        }
    }

    @SqlContractTest
    void theUsernameHistoryEndsWithTheCurrentNameEvenWhenAnOldNameReturns(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String uuid = uuid("renamer").toString();
            players.recordLogin(new LoginUpdate(uuid, "Alpha", null, null, null, null, NOW, Presence.OPEN));
            players.recordLogin(new LoginUpdate(uuid, "Beta", null, null, null, null, NOW.plusSeconds(1), Presence.OPEN));
            players.recordLogin(new LoginUpdate(uuid, "ALPHA", null, null, null, null, NOW.plusSeconds(2), Presence.OPEN));

            Player player = players.findByMinecraftUuid(uuid, PlayerParts.USERNAMES).orElseThrow();

            assertThat(player.getUsernames()).extracting(UsernameEntry::username).containsExactly("Beta", "ALPHA");
            assertThat(player.getUsernames().getLast().date()).isEqualTo(NOW.plusSeconds(2));
            assertThat(database.dsl().fetchSingle(PLAYER_USERNAMES, PLAYER_USERNAMES.USERNAME_LOWER.eq("alpha")).getFirstSeenAt())
                .isEqualTo(NOW);
        }
    }

    @SqlContractTest
    void aRetriedLoginCountsOnce(DialectTarget target) {
        RetryInjection retry = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retry)) {
            String id = login(PlayerRepositories.on(database).players(), "Steve", IP, NOW);

            assertThat(retry.injected()).isPositive();
            assertThat(address(database, id, IP).getLoginCount()).isEqualTo(1L);
            assertThat(database.dsl().fetchCount(PLAYERS)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aFullAggregateRoundTrips(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            PlayerRepository players = repositories.players();
            Map<String, Object> extra = new LinkedHashMap<>(Map.of(
                "dotted.key", Map.of("$nested", List.of("é", "😀")),
                "flag", true));
            Player player = Player.builder()
                .id("player000000001")
                .minecraftUuid(uuid("full"))
                .usernames(new ArrayList<>(List.of(new UsernameEntry("Old", NOW.minusSeconds(60)), new UsernameEntry("New", NOW))))
                .ipAddresses(new ArrayList<>(List.of(IPEntry.builder().ipAddress(IP).country("US").proxy(true)
                    .vpnStatus(VpnStatus.YES).firstLogin(NOW.minusSeconds(60)).lastLogin(NOW).loginCount(4).build())))
                .notes(new ArrayList<>(List.of(new NoteEntry("note-1", "watch", NOW, "Moderator", null, PlayerNoteKind.NOTE),
                    new NoteEntry("note-2", "spam", NOW, "Moderator", null, PlayerNoteKind.WARNING))))
                .data(extra)
                .build();
            player.data().setFirstJoin(NOW.minusSeconds(60));
            player.data().setTotalPlaytimeSeconds(90);

            PlayerFixtures.seed(repositories, player);
            Punishment punishment = PlayerFixtures.insert(repositories.punishments(), player.getId(),
                PlayerFixtures.punishment(2, ResolvedCategory.BAN, NOW, NOW, null));

            Player found = players.findByMinecraftUuid(uuid("full").toString().toUpperCase(Locale.ROOT), PlayerParts.values()).orElseThrow();

            assertThat(found.getId()).isEqualTo(player.getId());
            assertThat(found.getUsernames()).isEqualTo(player.getUsernames());
            assertThat(found.getIpAddresses()).isEqualTo(player.getIpAddresses());
            assertThat(found.getNotes()).isEqualTo(player.getNotes());
            assertThat(found.getPunishments()).extracting(Punishment::getId).containsExactly(punishment.getId());
            assertThat(found.data().firstJoin()).isEqualTo(NOW.minusSeconds(60));
            assertThat(found.data().totalPlaytimeSeconds().longValue()).isEqualTo(90L);
            assertThat(found.data().extra()).isEqualTo(player.data().extra());
        }
    }

    @SqlContractTest
    void withoutPartsThePlayerStillCarriesItsCurrentName(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            login(players, "Steve", IP, NOW);

            Player player = players.findByMinecraftUuid(uuid("Steve").toString()).orElseThrow();

            assertThat(player.getUsernames()).extracting(UsernameEntry::username).containsExactly("Steve");
            assertThat(player.getIpAddresses()).isEmpty();
        }
    }

    @SqlContractTest
    void batchLookupsReturnEveryRequestedPlayer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            List<String> ids = new ArrayList<>();
            List<String> uuids = new ArrayList<>();
            IntStream.range(0, 520).forEach(index -> {
                ids.add(login(repositories.players(), "player" + index, null, NOW));
                uuids.add(uuid("player" + index).toString());
            });
            PlayerFixtures.insert(repositories.punishments(), ids.getLast(),
                PlayerFixtures.punishment(1, ResolvedCategory.MUTE, NOW, NOW, null));

            List<Player> byUuid = repositories.players().findByMinecraftUuids(uuids, PlayerParts.PUNISHMENTS);

            assertThat(byUuid).extracting(Player::getId).containsExactlyElementsOf(ids.stream().sorted().toList());
            assertThat(byUuid.stream().mapToInt(player -> player.getPunishments().size()).sum()).isEqualTo(1);
            assertThat(repositories.players().findByIds(ids)).hasSize(520);
        }
    }

    @SqlContractTest
    void findByUsernamePrefersTheCurrentNameThenTheOnlinePlayer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String renamed = uuid("renamed").toString();
            players.recordLogin(new LoginUpdate(renamed, "Target", null, null, null, null, NOW.plusSeconds(10), Presence.OPEN));
            players.recordLogin(new LoginUpdate(renamed, "Elsewhere", null, null, null, null, NOW.plusSeconds(20), Presence.OPEN));
            String offline = uuid("offline").toString();
            players.recordLogin(new LoginUpdate(offline, "target", null, null, null, null, NOW.plusSeconds(5), Presence.OPEN));
            players.markOffline(offline, null, NOW.plusSeconds(6));

            assertThat(players.findByUsernameIgnoreCase("TARGET").orElseThrow().getMinecraftUuid().toString()).isEqualTo(offline);

            String online = uuid("online").toString();
            players.recordLogin(new LoginUpdate(online, "Target", null, null, null, null, NOW, Presence.OPEN));

            assertThat(players.findByUsernameIgnoreCase("target").orElseThrow().getMinecraftUuid().toString()).isEqualTo(online);
            assertThat(players.findByUsernameIgnoreCase("targ")).isEmpty();
        }
    }

    @SqlContractTest
    void searchRanksExactBeforePrefixBeforeContainsOfThreeCharactersAndTreatsWildcardsLiterally(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            for (String name : List.of("aaRook", "Rook", "Rookie", "za_bz", "zaxbz", "50%off", "50xoff", "wow!")) {
                login(players, name, null, NOW);
            }

            assertThat(names(players.search("ROOK", 100))).containsExactly("Rook", "Rookie", "aaRook");
            assertThat(names(players.search("rook", 1))).containsExactly("Rook");
            assertThat(names(players.search("a_b", 100))).containsExactly("za_bz");
            assertThat(names(players.search("50%", 100))).containsExactly("50%off");
            assertThat(names(players.search("0%o", 100))).containsExactly("50%off");
            assertThat(names(players.search("ow!", 100))).containsExactly("wow!");
            assertThat(names(players.search("ok", 100))).isEmpty();
        }
    }

    @SqlContractTest
    void searchFindsAPastName(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String uuid = uuid("renamed").toString();
            players.recordLogin(new LoginUpdate(uuid, "Before", null, null, null, null, NOW, Presence.OPEN));
            players.recordLogin(new LoginUpdate(uuid, "After", null, null, null, null, NOW.plusSeconds(1), Presence.OPEN));

            assertThat(names(players.search("befo", 100))).containsExactly("After");
        }
    }

    @SqlContractTest
    void addressSharersExcludeThePlayerItselfAndHonourTheLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String self = login(players, "self", IP, NOW);
            String first = login(players, "first", IP, NOW);
            String second = login(players, "second", IP, NOW.plusSeconds(1));
            login(players, "elsewhere", "198.51.100.1", NOW);

            AddressSharers all = players.findRecentByIps(List.of(IP), self, 20);
            assertThat(all.players()).extracting(Player::getId).containsExactly(second, first);
            assertThat(all.truncated()).isFalse();
            AddressSharers one = players.findRecentByIps(List.of(IP), self, 1);
            assertThat(one.players()).extracting(Player::getId).containsExactly(second);
            assertThat(one.truncated()).isTrue();
            assertThat(players.findRecentByIps(List.of(), self, 20).players()).isEmpty();
        }
    }

    @SqlContractTest
    void aCrowdedAddressListsTheMostRecentlySeenSharersFirst(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String self = login(players, "self", IP, NOW);
            List<String> byRecency = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                byRecency.addFirst(login(players, "sharer" + i, IP, NOW.plusSeconds(i + 1L)));
            }
            login(players, "sharer0", "198.51.100.9", NOW.plusSeconds(100));

            AddressSharers recent = players.findRecentByIps(List.of(IP), self, 20);

            assertThat(recent.players()).extracting(Player::getId).containsExactlyElementsOf(byRecency.subList(0, 20));
            assertThat(recent.truncated()).isTrue();
        }
    }

    @SqlContractTest
    void updateIpGeoForAddressOverwritesEveryRowOfThatAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String first = login(players, "Steve", IP, NOW);
            String second = login(players, "Alex", IP, NOW);

            assertThat(players.updateIpGeoForAddress(IP, new IpGeo("CA", "Ontario", "AS456", true, true))).isEqualTo(2);
            assertThat(players.updateIpGeoForAddress(IP, new IpGeo("CA", "Ontario", "AS456", true, true))).isZero();
            assertThat(players.updateIpGeoForAddress("198.51.100.9", new IpGeo("CA", null, null, false, false))).isZero();

            for (String id : List.of(first, second)) {
                PlayerIpsRecord stored = address(database, id, IP);
                assertThat(stored.getCountry()).isEqualTo("CA");
                assertThat(stored.getRegion()).isEqualTo("Ontario");
                assertThat(stored.getAsn()).isEqualTo("AS456");
                assertThat(stored.getIsProxy()).isTrue();
                assertThat(stored.getIsHosting()).isTrue();
            }

            assertThat(players.updateIpGeoForAddress(IP, new IpGeo("CA", null, "AS456", true, true))).isEqualTo(2);
            assertThat(address(database, first, IP).getRegion()).isNull();
        }
    }

    @SqlContractTest
    void updateIpGeoForAddressReachesEveryPlayerOfACrowdedAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            int accounts = AddressGeoRows.ADDRESS_ROWS_PER_UNIT + 1;
            IntStream.range(0, accounts).forEach(index -> login(players, "player" + index, IP, NOW));

            assertThat(players.updateIpGeoForAddress(IP, new IpGeo("CA", null, null, false, false))).isEqualTo(accounts);

            assertThat(database.dsl().fetchCount(PLAYER_IPS, PLAYER_IPS.COUNTRY.eq("CA"))).isEqualTo(accounts);
        }
    }

    @SqlContractTest
    void eachAddressCarriesItsVpnStatusAndAnUnlookedAddressIsUnknown(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            login(players, "Steve", "198.51.100.1", NOW);
            login(players, "Steve", "198.51.100.2", new IpGeo("US", null, null, true, false), NOW.plusSeconds(1));
            login(players, "Steve", "198.51.100.3", NOW.plusSeconds(2));
            login(players, "Steve", "198.51.100.4", NOW.plusSeconds(3));
            database.unitOfWork().write(() -> {
                database.dsl().executeInsert(new IpLookupsRecord("198.51.100.3", IpLookupProvider.VPNAPI.id(), null, null, null,
                    VpnStatus.NO.name(), false, NOW));
                database.dsl().executeInsert(new IpLookupsRecord("198.51.100.4", IpLookupProvider.VPNAPI.id(), null, null, null,
                    VpnStatus.YES.name(), false, NOW));
            });

            Player player = players.findByMinecraftUuid(uuid("Steve").toString(), PlayerParts.IPS).orElseThrow();

            assertThat(player.getIpAddresses()).extracting(IPEntry::getIpAddress, IPEntry::getVpnStatus).containsExactly(
                tuple("198.51.100.1", VpnStatus.UNKNOWN),
                tuple("198.51.100.2", VpnStatus.YES),
                tuple("198.51.100.3", VpnStatus.NO),
                tuple("198.51.100.4", VpnStatus.YES));
        }
    }

    @SqlContractTest
    void disconnectAddsPlaytimeAndUpdateServerMovesThePlayer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            String uuid = uuid("Steve").toString();

            assertThat(players.updateLastServer(uuid, "survival")).isTrue();
            assertThat(players.markOffline(uuid, null, NOW.plusSeconds(30))).isTrue();
            assertThat(players.markOffline(uuid, null, NOW.plusSeconds(90))).isFalse();
            login(players, "Steve", null, NOW.plusSeconds(100));
            assertThat(players.markOffline(uuid, null, NOW.plusSeconds(112))).isTrue();

            PlayersRecord stored = header(database, id);
            assertThat(stored.getIsOnline()).isFalse();
            assertThat(stored.getLastLogoutAt()).isEqualTo(NOW.plusSeconds(112));
            assertThat(stored.getTotalPlaytimeSeconds()).isEqualTo(42L);
            assertThat(stored.getLastServerName()).isEqualTo("survival");
            assertThat(players.markOffline(uuid("nobody").toString(), null, NOW)).isFalse();
            assertThat(players.updateLastServer(uuid("nobody").toString(), "hub")).isFalse();
        }
    }

    @SqlContractTest
    void aLoginWithoutPresenceRecordsTheNameAndAddressButOpensNoSession(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String uuid = uuid("Steve").toString();

            LoginRecord refused = players.recordLogin(new LoginUpdate(uuid, "Steve", IP, null, "hub", "skin", NOW, Presence.NONE));

            assertThat(refused.created()).isTrue();
            PlayersRecord fresh = header(database, refused.playerId());
            assertThat(fresh.getUsername()).isEqualTo("Steve");
            assertThat(fresh.getLastSkinHash()).isEqualTo("skin");
            assertThat(fresh.getIsOnline()).isFalse();
            assertThat(fresh.getLastLoginAt()).isNull();
            assertThat(fresh.getFirstJoinAt()).isNull();
            assertThat(fresh.getSessionServerName()).isNull();
            assertThat(database.dsl().fetchCount(PLAYER_IPS, PLAYER_IPS.PLAYER_ID.eq(refused.playerId()))).isEqualTo(1);

            login(players, "Steve", null, NOW.plusSeconds(10));
            players.recordLogin(new LoginUpdate(uuid, "Renamed", IP, null, "other", null, NOW.plusSeconds(20), Presence.NONE));

            PlayersRecord online = header(database, refused.playerId());
            assertThat(online.getUsername()).isEqualTo("Renamed");
            assertThat(online.getIsOnline()).isTrue();
            assertThat(online.getLastLoginAt()).isEqualTo(NOW.plusSeconds(10));
            assertThat(online.getFirstJoinAt()).isEqualTo(NOW.plusSeconds(10));
        }
    }

    @SqlContractTest
    void aDisconnectEndsOnlyTheSessionItStarted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            String uuid = uuid("Steve").toString();
            login(players, "Steve", null, NOW.plusSeconds(60));

            assertThat(players.markOffline(uuid, NOW, NOW.plusSeconds(61))).isFalse();
            assertThat(header(database, id).getIsOnline()).isTrue();
            assertThat(players.markOffline(uuid, NOW.plusSeconds(60), NOW.plusSeconds(90))).isTrue();

            PlayersRecord stored = header(database, id);
            assertThat(stored.getIsOnline()).isFalse();
            assertThat(stored.getTotalPlaytimeSeconds()).isEqualTo(90L);
        }
    }

    @SqlContractTest
    void aServerSwitchKeepsTheSessionWithTheCoreThatLoggedThePlayerIn(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String uuid = uuid("Steve").toString();
            String id = players.recordLogin(new LoginUpdate(uuid, "Steve", null, null, "proxy", null, NOW, Presence.OPEN)).playerId();

            assertThat(players.updateLastServer(uuid, "lobby")).isTrue();

            assertThat(onlineOn(database, "proxy")).containsExactly(uuid);
            assertThat(onlineOn(database, "lobby")).isEmpty();
            assertThat(header(database, id).getLastServerName()).isEqualTo("lobby");
            assertThat(header(database, id).getSessionServerName()).isEqualTo("proxy");

            players.recordLogin(new LoginUpdate(uuid, "Steve", null, null, "proxy-two", null, NOW.plusSeconds(60), Presence.OPEN));

            assertThat(onlineOn(database, "proxy")).isEmpty();
            assertThat(onlineOn(database, "proxy-two")).containsExactly(uuid);
        }
    }

    @SqlContractTest
    void onlinePlayersAreFilteredByServerAndMarkedOfflineInChunks(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            List<String> hub = new ArrayList<>();
            IntStream.range(0, 510).forEach(index -> {
                String uuid = uuid("hub" + index).toString();
                players.recordLogin(new LoginUpdate(uuid, "hub" + index, null, null, "hub", null, NOW, Presence.OPEN));
                hub.add(uuid);
            });
            String lobby = uuid("lobby").toString();
            players.recordLogin(new LoginUpdate(lobby, "lobby", null, null, "lobby", null, NOW, Presence.OPEN));

            assertThat(onlineOn(database, "hub")).containsExactlyInAnyOrderElementsOf(hub);
            assertThat(players.findAllOnlineUuids()).hasSize(511);
            assertThat(players.findOnline(null, 5)).hasSize(5);
            assertThat(allOnlineInPagesOf(players, 200)).hasSize(511).doesNotHaveDuplicates();

            assertThat(players.reconcileSessions(settled(Set.of(), "hub", NOW.plusSeconds(7)))).hasSize(510);
            assertThat(players.reconcileSessions(settled(Set.of(), "hub", NOW.plusSeconds(20)))).isEmpty();
            assertThat(players.findAllOnlineUuids()).isEqualTo(Set.of(lobby));
            assertThat(players.findByMinecraftUuids(hub.subList(0, 1)).getFirst().data().totalPlaytimeSeconds())
                .isEqualTo(7L);
        }
    }

    @SqlContractTest
    void reconcilingManyPlayersEndsAndResumesEverySessionAcrossChunks(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            Map<String, Long> expectedPlaytime = new LinkedHashMap<>();
            IntStream.range(0, 505).forEach(index -> {
                String uuid = uuid("leaver" + index).toString();
                players.recordLogin(new LoginUpdate(uuid, "leaver" + index, null, null, "hub", null,
                    NOW.plusSeconds(index % 10), Presence.OPEN));
                expectedPlaytime.put(uuid, 30L - index % 10);
            });

            assertThat(players.reconcileSessions(settled(Set.of(), "hub", NOW.plusSeconds(30)))).hasSize(505);

            assertThat(players.findAllOnlineUuids()).isEmpty();
            Map<String, Long> playtime = new LinkedHashMap<>();
            players.findByMinecraftUuids(expectedPlaytime.keySet()).forEach(player ->
                playtime.put(player.getMinecraftUuid().toString(), player.data().totalPlaytimeSeconds().longValue()));
            assertThat(playtime).containsExactlyInAnyOrderEntriesOf(expectedPlaytime);

            assertThat(players.reconcileSessions(settled(expectedPlaytime.keySet(), "hub", NOW.plusSeconds(60)))).hasSize(505);
            assertThat(onlineOn(database, "hub")).hasSize(505);
            assertThat(players.reconcileSessions(settled(Set.of(), "hub", NOW.plusSeconds(90)))).hasSize(505);

            Map<String, Long> resumedPlaytime = new LinkedHashMap<>();
            players.findByMinecraftUuids(expectedPlaytime.keySet()).forEach(player ->
                resumedPlaytime.put(player.getMinecraftUuid().toString(), player.data().totalPlaytimeSeconds().longValue()));
            Map<String, Long> expectedResumedPlaytime = new LinkedHashMap<>();
            expectedPlaytime.forEach((uuid, seconds) -> expectedResumedPlaytime.put(uuid, seconds + 60L));
            assertThat(resumedPlaytime).containsExactlyInAnyOrderEntriesOf(expectedResumedPlaytime);
        }
    }

    @SqlContractTest
    void aReportResumesListedPlayersAfterTheirSessionWasLostAndEndsTheAbsentOnes(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String stays = uuid("Stays").toString();
            String left = uuid("Left").toString();
            String staysId = players.recordLogin(new LoginUpdate(stays, "Stays", null, null, null, null, NOW, Presence.OPEN)).playerId();
            players.recordLogin(new LoginUpdate(left, "Left", null, null, "proxy", null, NOW, Presence.OPEN));
            database.unitOfWork().write(() -> database.dsl().update(PLAYERS)
                .set(PLAYERS.IS_ONLINE, false)
                .set(PLAYERS.LAST_LOGOUT_AT, PLAYERS.LAST_LOGIN_AT)
                .where(PLAYERS.ID.eq(staysId))
                .execute());
            SessionReport report = settled(Set.of(stays), "proxy", NOW.plusSeconds(60));

            assertThat(players.hasSessionChanges(report)).isTrue();
            assertThat(players.reconcileSessions(report)).containsExactlyInAnyOrder(stays, left);

            assertThat(onlineOn(database, "proxy")).containsExactly(stays);
            PlayersRecord resumed = header(database, staysId);
            assertThat(resumed.getSessionServerName()).isEqualTo("proxy");
            assertThat(resumed.getLastLoginAt()).isEqualTo(NOW);
            assertThat(players.hasSessionChanges(report)).isFalse();
            assertThat(players.markOffline(stays, null, NOW.plusSeconds(90))).isTrue();
            assertThat(header(database, staysId).getTotalPlaytimeSeconds()).isEqualTo(90L);
        }
    }

    @SqlContractTest
    void aReportWithoutAServerNameOwnsOnlyTheSessionsWithoutAServer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String lobby = uuid("Lobby").toString();
            String survival = uuid("Survival").toString();
            String returning = uuid("Returning").toString();
            String nameless = uuid("Nameless").toString();
            players.recordLogin(new LoginUpdate(lobby, "Lobby", null, null, "lobby", null, NOW, Presence.OPEN));
            players.recordLogin(new LoginUpdate(survival, "Survival", null, null, "survival", null, NOW, Presence.OPEN));
            players.recordLogin(new LoginUpdate(returning, "Returning", null, null, "lobby", null, NOW, Presence.OPEN));
            players.recordLogin(new LoginUpdate(nameless, "Nameless", null, null, null, null, NOW, Presence.OPEN));
            assertThat(players.reconcileSessions(settled(Set.of(lobby, survival), "lobby", NOW.plusSeconds(30))))
                .containsExactly(returning);

            assertThat(players.reconcileSessions(new SessionReport(Set.of(lobby, returning, nameless), null,
                NOW.plusSeconds(60), NOW.plusSeconds(60)))).containsExactly(returning);
            assertThat(onlineWithoutServer(database)).containsExactlyInAnyOrder(returning, nameless);

            assertThat(players.reconcileSessions(new SessionReport(Set.of(lobby), " ",
                NOW.plusSeconds(90), NOW.plusSeconds(90)))).containsExactlyInAnyOrder(returning, nameless);

            assertThat(players.findAllOnlineUuids()).containsExactlyInAnyOrder(lobby, survival);
            assertThat(onlineWithoutServer(database)).isEmpty();
        }
    }

    @SqlContractTest
    void aResumedSessionCountsPlaytimeFromWhereTheEndedOneStopped(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String uuid = uuid("Steve").toString();
            String id = players.recordLogin(new LoginUpdate(uuid, "Steve", null, null, "proxy", null, NOW, Presence.OPEN)).playerId();

            assertThat(players.reconcileSessions(settled(Set.of(), "proxy", NOW.plusSeconds(40)))).containsExactly(uuid);
            assertThat(header(database, id).getTotalPlaytimeSeconds()).isEqualTo(40L);
            assertThat(players.reconcileSessions(settled(Set.of(uuid), "proxy", NOW.plusSeconds(100)))).containsExactly(uuid);

            assertThat(players.findByMinecraftUuids(List.of(uuid)).getFirst().data().playtimeSecondsAt(NOW.plusSeconds(130)))
                .isEqualTo(130L);
            assertThat(players.markOffline(uuid, null, NOW.plusSeconds(130))).isTrue();
            PlayersRecord ended = header(database, id);
            assertThat(ended.getTotalPlaytimeSeconds()).isEqualTo(130L);
            assertThat(ended.getLastLoginAt()).isEqualTo(NOW);

            login(players, "Steve", null, NOW.plusSeconds(200));
            assertThat(players.markOffline(uuid, null, NOW.plusSeconds(210))).isTrue();
            assertThat(header(database, id).getTotalPlaytimeSeconds()).isEqualTo(140L);
        }
    }

    @SqlContractTest
    void aReportLeavesSessionsThatChangedWhileItWasOnTheWay(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String joined = uuid("Joined").toString();
            String quit = uuid("Quit").toString();
            String joinedId = players.recordLogin(new LoginUpdate(joined, "Joined", null, null, "proxy", null, NOW.plusSeconds(50), Presence.OPEN))
                .playerId();
            String quitId = players.recordLogin(new LoginUpdate(quit, "Quit", null, null, "proxy", null, NOW, Presence.OPEN)).playerId();
            players.markOffline(quit, null, NOW.plusSeconds(50));
            SessionReport report = new SessionReport(Set.of(quit), "proxy", NOW.plusSeconds(30), NOW.plusSeconds(60));

            assertThat(players.hasSessionChanges(report)).isFalse();
            assertThat(players.reconcileSessions(report)).isEmpty();

            assertThat(header(database, joinedId).getIsOnline()).isTrue();
            assertThat(header(database, quitId).getIsOnline()).isFalse();
            assertThat(players.reconcileSessions(settled(Set.of(quit), "proxy", NOW.plusSeconds(120))))
                .containsExactlyInAnyOrder(joined, quit);
        }
    }

    @SqlContractTest
    void aReportNeverTouchesSessionsOfAnotherServer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String elsewhere = uuid("Elsewhere").toString();
            String elsewhereId = players.recordLogin(new LoginUpdate(elsewhere, "Elsewhere", null, null, "proxy-two", null, NOW, Presence.OPEN))
                .playerId();

            assertThat(players.reconcileSessions(settled(Set.of(elsewhere), "proxy", NOW.plusSeconds(60)))).isEmpty();
            assertThat(players.reconcileSessions(settled(Set.of(), "proxy", NOW.plusSeconds(60)))).isEmpty();

            assertThat(header(database, elsewhereId).getSessionServerName()).isEqualTo("proxy-two");
            assertThat(onlineOn(database, "proxy-two")).containsExactly(elsewhere);
        }
    }

    @SqlContractTest
    void findOrCreateCreatesAMinimalPlayerForAnUnknownUuid(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String known = login(players, "Known", null, NOW);
            String knownUuid = uuid("Known").toString().toUpperCase(Locale.ROOT);
            String unknownUuid = uuid("Stranger").toString();

            Map<String, String> ids = players.findOrCreateIdsByMinecraftUuid(
                Map.of(knownUuid, "Known", unknownUuid, "Stranger", "not-a-uuid", "Nobody"), NOW);

            assertThat(ids).containsEntry(knownUuid, known).containsKey(unknownUuid).doesNotContainKey("not-a-uuid");
            PlayersRecord created = header(database, ids.get(unknownUuid));
            assertThat(created.getUsername()).isEqualTo("Stranger");
            assertThat(created.getIsOnline()).isFalse();
            assertThat(created.getFirstJoinAt()).isNull();

            LoginRecord login = players.recordLogin(new LoginUpdate(unknownUuid, "Stranger", null, null, null, null, NOW.plusSeconds(1), Presence.OPEN));
            assertThat(login.created()).isFalse();
            assertThat(header(database, login.playerId()).getFirstJoinAt()).isEqualTo(NOW.plusSeconds(1));
        }
    }

    @SqlContractTest
    void concurrentNotesOfOnePlayerAllLandWithDistinctSequenceNumbers(DialectTarget target) throws Exception {
        AtomicInteger retries = new AtomicInteger();
        WriteAttemptHook countingRetries = attempt -> {
            if (attempt > 1) {
                retries.incrementAndGet();
            }
        };
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countingRetries)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            List<Callable<Object>> appends = IntStream.range(0, CONCURRENT_APPENDS)
                .<Callable<Object>>mapToObj(index -> () -> {
                    players.addNote(id, new NoteEntry("note-" + index, "text", NOW, "Moderator", null, PlayerNoteKind.NOTE));
                    return index;
                })
                .toList();

            try (var executor = Executors.newFixedThreadPool(CONCURRENT_APPENDS)) {
                for (var append : executor.invokeAll(appends)) {
                    append.get();
                }
            }

            assertThat(database.dsl().select(PLAYER_NOTES.SEQ).from(PLAYER_NOTES).orderBy(PLAYER_NOTES.SEQ).fetch(PLAYER_NOTES.SEQ))
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
            assertThat(retries).hasValue(0);
        }
    }

    @SqlContractTest
    void notificationsAreOrderedByCreationAndAreAcknowledgedById(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            players.addNotification(id, notification("b", "second", NOW.plusSeconds(1)));
            players.addNotification(id, notification("a", "first", NOW));

            List<PlayerNotification> pending = players.findNotifications(List.of(id)).get(id);

            assertThat(pending).extracting(PlayerNotification::id).containsExactly("a", "b");
            assertThat(pending.getFirst().createdAt()).isEqualTo(NOW);
            assertThat(players.acknowledgeNotifications(id, List.of("a", "missing"))).isEqualTo(1);
            assertThat(players.findNotifications(List.of(id)).get(id)).extracting(PlayerNotification::id).doesNotContain("a");
        }
    }

    @SqlContractTest
    void aNotificationKeepsItsTypeMessageAndDataAndStoresNoEmptyData(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("ticketId", "T-1");
            data.put("count", 2);
            players.addNotification(id, new PlayerNotification("typed", "TICKET_REPLY", "Staff replied", data, NOW));
            players.addNotification(id, notification("plain", "Hello", NOW.plusSeconds(1)));

            assertThat(players.findNotifications(List.of(id)).get(id)).containsExactly(
                new PlayerNotification("typed", "TICKET_REPLY", "Staff replied", data, NOW),
                notification("plain", "Hello", NOW.plusSeconds(1)));
            assertThat(database.dsl().select(PLAYER_NOTIFICATIONS.DATA_JSON).from(PLAYER_NOTIFICATIONS)
                .where(PLAYER_NOTIFICATIONS.ID.eq("plain")).fetchOne(PLAYER_NOTIFICATIONS.DATA_JSON)).isNull();
        }
    }

    @SqlContractTest
    void aNotificationTypeOverItsColumnIsRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);

            assertThatThrownBy(() -> players.addNotification(id,
                new PlayerNotification("long", "x".repeat(65), "Hello", Map.of(), NOW)))
                .isInstanceOf(ValueTooLongException.class);
            assertThat(database.dsl().fetchCount(PLAYER_NOTIFICATIONS)).isZero();
        }
    }

    @SqlContractTest
    void banHoldersAndLinkedCountsIncludePunishmentsWaitingToStart(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            PlayerRepository players = repositories.players();
            PunishmentRepository punishments = repositories.punishments();
            String banned = login(players, "banned", null, NOW);
            String waiting = login(players, "waiting", null, NOW);
            String muted = login(players, "muted", null, NOW);
            String queued = login(players, "queued", null, NOW);
            String pardoned = login(players, "pardoned", null, NOW);
            String kicked = login(players, "kicked", null, NOW);
            PlayerFixtures.insert(punishments, banned, PlayerFixtures.punishment(2, ResolvedCategory.BAN, NOW, NOW, DAY_MILLIS));
            PlayerFixtures.insert(punishments, waiting, PlayerFixtures.punishment(2, ResolvedCategory.BAN, NOW, null, DAY_MILLIS));
            PlayerFixtures.insert(punishments, muted, PlayerFixtures.punishment(1, ResolvedCategory.MUTE, NOW, NOW, null));
            Punishment queuedMute = PlayerFixtures.punishment(1, ResolvedCategory.MUTE, NOW, NOW, DAY_MILLIS);
            queuedMute.data().setStatus(PunishmentStatus.UNSTARTED);
            PlayerFixtures.insert(punishments, queued, queuedMute);
            Punishment pardonedBan = PlayerFixtures.punishment(2, ResolvedCategory.BAN, NOW, null, DAY_MILLIS);
            pardonedBan.getModifications().add(new PunishmentModification("M1", PunishmentModificationType.MANUAL_PARDON.name(),
                NOW, "Moderator", null, "", null, null, null));
            PlayerFixtures.insert(punishments, pardoned, pardonedBan);
            Punishment pendingKick = PlayerFixtures.punishment(0, ResolvedCategory.BAN, NOW, null, null);
            pendingKick.data().setStatus(PunishmentStatus.UNSTARTED);
            PlayerFixtures.insert(punishments, kicked, pendingKick);
            List<String> all = List.of(banned, waiting, muted, queued, pardoned, kicked);
            Instant expiry = NOW.plusMillis(DAY_MILLIS);

            assertThat(players.findEnforcedBanHolders(all, expiry)).containsExactlyInAnyOrder(banned, waiting);
            assertThat(players.findEnforcedBanHolders(all, expiry.plusMillis(1))).containsExactly(waiting);
            assertThat(players.countActiveByPlayer(all, NOW)).containsExactlyInAnyOrderEntriesOf(Map.of(
                banned, new ActiveCounts(1, 0),
                waiting, new ActiveCounts(1, 0),
                muted, new ActiveCounts(0, 1),
                queued, new ActiveCounts(0, 1)));
        }
    }

    @SqlContractTest
    void pruningDeletesOnlyAddressesUnseenSinceTheCutoff(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            Instant cutoff = NOW.minus(Duration.ofDays(365));
            login(players, "stale1", "198.51.100.1", cutoff.minusMillis(1));
            login(players, "stale2", "198.51.100.2", cutoff.minusSeconds(60));
            login(players, "stale3", "198.51.100.3", cutoff.minusSeconds(90));
            String boundary = login(players, "boundary", "198.51.100.4", cutoff);
            String returning = login(players, "returning", "198.51.100.5", cutoff.minusSeconds(60));
            login(players, "returning", "198.51.100.5", NOW);

            IpPruneBatch first = players.pruneIpsUnseenSince(cutoff, NOW, null, 2);
            assertThat(first.deleted()).isEqualTo(2L);
            IpPruneBatch second = players.pruneIpsUnseenSince(cutoff, NOW, first.next().orElseThrow(), 2);
            assertThat(second.deleted()).isEqualTo(1L);
            assertThat(second.next()).isEmpty();
            assertThat(players.pruneIpsUnseenSince(cutoff, NOW, null, 2)).isEqualTo(new IpPruneBatch(0L, null));

            assertThat(database.dsl().select(PLAYER_IPS.PLAYER_ID).from(PLAYER_IPS).fetch(PLAYER_IPS.PLAYER_ID))
                .containsExactlyInAnyOrder(boundary, returning);
        }
    }

    @SqlContractTest
    void pruningResumesAfterTheCursorInsteadOfRescanningFromTheStart(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            Instant cutoff = NOW.minus(Duration.ofDays(365));
            login(players, "stale1", "198.51.100.1", cutoff.minusSeconds(1));
            login(players, "stale2", "198.51.100.2", cutoff.minusSeconds(1));
            IpHistoryKey last = database.dsl().select(PLAYER_IPS.PLAYER_ID, PLAYER_IPS.IP).from(PLAYER_IPS)
                .orderBy(PLAYER_IPS.PLAYER_ID.desc(), PLAYER_IPS.IP.desc()).limit(1)
                .fetchSingle(row -> new IpHistoryKey(row.value1(), row.value2()));

            assertThat(players.pruneIpsUnseenSince(cutoff, NOW, last, 10)).isEqualTo(new IpPruneBatch(0L, null));

            assertThat(database.dsl().fetchCount(PLAYER_IPS)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void pruningSkipsRowsRetainedUntilLaterAndRemovesThemOnceThatPasses(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            Instant cutoff = NOW.minus(Duration.ofDays(365));
            Instant old = cutoff.minusSeconds(60);
            String retained = login(players, "retained", "198.51.100.1", old);
            String expired = login(players, "expired", "198.51.100.2", old);
            login(players, "standard", "198.51.100.3", old);
            String recent = login(players, "recent", "198.51.100.4", cutoff);
            retain(database, retained, NOW.plusSeconds(1));
            retain(database, expired, NOW.minusMillis(1));

            assertThat(players.pruneIpsUnseenSince(cutoff, NOW, null, 10).deleted()).isEqualTo(2L);

            assertThat(database.dsl().select(PLAYER_IPS.PLAYER_ID).from(PLAYER_IPS).fetch(PLAYER_IPS.PLAYER_ID))
                .containsExactlyInAnyOrder(retained, recent);
            assertThat(players.pruneIpsUnseenSince(cutoff, NOW.plusSeconds(2), null, 10).deleted()).isEqualTo(1L);
        }
    }

    @SqlContractTest
    void aLiveSightingEndsTheRetentionOfAnImportedAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, NOW.minus(Duration.ofDays(500)));
            retain(database, id, NOW.plus(Duration.ofDays(3650)));

            login(players, "Steve", IP, NOW);

            assertThat(address(database, id, IP).getRetainedUntilAt()).isNull();
        }
    }

    @SqlContractTest
    void everyNoteIsReachedNewestFirstEvenWhenManyShareOneMoment(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, NOW);
            String other = login(players, "Alex", IP, NOW);
            players.addNote(other, new NoteEntry("foreign", "text", NOW, "Moderator", null, PlayerNoteKind.NOTE));
            for (int index = 0; index < 7; index++) {
                players.addNote(id, new NoteEntry("note-" + index, "text", NOW.plusSeconds(index / 3), "Moderator", null,
                    PlayerNoteKind.NOTE));
            }

            List<String> seen = new ArrayList<>();
            PlayerNotePage page = players.newestNotes(id, null, 2);
            page.notes().forEach(note -> seen.add(note.getId()));
            while (page.next() != null) {
                page = players.newestNotes(id, page.next(), 2);
                page.notes().forEach(note -> seen.add(note.getId()));
            }

            assertThat(seen).containsExactly("note-6", "note-5", "note-4", "note-3", "note-2", "note-1", "note-0");
        }
    }

    @SqlContractTest
    void deletingAPlayerCascadesToEveryChild(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", IP, NOW);
            String other = login(players, "Alex", IP, NOW);
            players.addNote(id, new NoteEntry("note", "text", NOW, "Moderator", null, PlayerNoteKind.WARNING));
            players.addNotification(id, notification("n", "Hello", NOW));
            players.linkUnverified(id, List.of(other), NOW);

            database.unitOfWork().write(() -> database.dsl().deleteFrom(PLAYERS).where(PLAYERS.ID.eq(id)).execute());

            assertThat(database.dsl().fetchCount(PLAYER_NOTES)).isZero();
            assertThat(database.dsl().fetchCount(PLAYER_NOTIFICATIONS)).isZero();
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isZero();
            assertThat(database.dsl().fetchCount(PLAYER_IPS, PLAYER_IPS.PLAYER_ID.eq(id))).isZero();
            assertThat(database.dsl().fetchCount(PLAYER_USERNAMES, PLAYER_USERNAMES.PLAYER_ID.eq(id))).isZero();
        }
    }

    private static List<String> allOnlineInPagesOf(PlayerRepository players, int pageSize) {
        List<String> ids = new ArrayList<>();
        String after = null;
        List<Player> page;
        do {
            page = players.findOnline(after, pageSize);
            page.forEach(player -> ids.add(player.getId()));
            after = page.isEmpty() ? after : page.getLast().getId();
        } while (page.size() == pageSize);
        return ids;
    }

        private static List<String> names(List<Player> players) {
        return players.stream().map(player -> player.getUsernames().getLast().username()).toList();
    }

    private static SessionReport settled(Set<String> present, String serverName, Instant at) {
        return new SessionReport(present, serverName, at, at);
    }

    private static Set<String> onlineOn(SqlTestDatabase database, String serverName) {
        return Set.copyOf(database.dsl().select(PLAYERS.MINECRAFT_UUID).from(PLAYERS)
            .where(PLAYERS.IS_ONLINE.eq(true))
            .and(PLAYERS.SESSION_SERVER_NAME.eq(serverName))
            .fetch(PLAYERS.MINECRAFT_UUID));
    }

    private static Set<String> onlineWithoutServer(SqlTestDatabase database) {
        return Set.copyOf(database.dsl().select(PLAYERS.MINECRAFT_UUID).from(PLAYERS)
            .where(PLAYERS.IS_ONLINE.eq(true))
            .and(PLAYERS.SESSION_SERVER_NAME.isNull())
            .fetch(PLAYERS.MINECRAFT_UUID));
    }

    private static PlayersRecord header(SqlTestDatabase database, String id) {
        return database.dsl().fetchSingle(PLAYERS, PLAYERS.ID.eq(id));
    }

    private static void retain(SqlTestDatabase database, String playerId, Instant until) {
        database.unitOfWork().write(() -> database.dsl().update(PLAYER_IPS)
            .set(PLAYER_IPS.RETAINED_UNTIL_AT, until)
            .where(PLAYER_IPS.PLAYER_ID.eq(playerId))
            .execute());
    }

    private static PlayerIpsRecord address(SqlTestDatabase database, String id, String ip) {
        return database.dsl().fetchSingle(PLAYER_IPS, PLAYER_IPS.PLAYER_ID.eq(id).and(PLAYER_IPS.IP.eq(ip)));
    }

    private static PlayerNotification notification(String id, String message, Instant createdAt) {
        return new PlayerNotification(id, PlayerNotification.GENERIC_TYPE, message, Map.of(), createdAt);
    }
}
