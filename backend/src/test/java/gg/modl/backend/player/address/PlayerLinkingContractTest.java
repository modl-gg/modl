package gg.modl.backend.player.address;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_LINKS;
import static gg.modl.backend.player.repository.PlayerFixtures.NOW;
import static gg.modl.backend.player.repository.PlayerFixtures.login;
import static gg.modl.backend.player.repository.PlayerFixtures.proxy;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.iplookup.model.IpFacts;
import gg.modl.backend.iplookup.model.IpLookup;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.iplookup.repository.JooqIpLookupRepository;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerFixtures;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;

class PlayerLinkingContractTest {
    private static final int LIMIT = 1000;
    private static final String HOME = "203.0.113.7";
    private static final String OFFICE = "203.0.113.8";
    private static final String VPN = "198.51.100.20";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void playersSharingAnAddressAreCandidatesHoweverFarApart(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String first = login(players, "first", HOME, NOW.minus(Duration.ofDays(200)));
            String second = login(players, "second", HOME, NOW);

            assertThat(players.findLinkCandidates(second, List.of(HOME), LIMIT))
                .containsExactly(LinkCandidate.unverified(first));
            assertThat(players.findLinkCandidates(first, List.of(HOME), LIMIT))
                .containsExactly(LinkCandidate.unverified(second));
        }
    }

    @SqlContractTest
    void onlyTheGivenAddressesAreConsidered(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            login(players, "player", OFFICE, NOW);
            String coworker = login(players, "coworker", OFFICE, NOW);
            login(players, "housemate", HOME, NOW);

            assertThat(players.findLinkCandidates(player, List.of(OFFICE), LIMIT))
                .containsExactly(LinkCandidate.unverified(coworker));
            assertThat(players.findLinkCandidates(player, List.of(), LIMIT)).isEmpty();
        }
    }

    @SqlContractTest
    void anAddressAVpnCheckClearedMarksTheCandidateClean(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            String sibling = login(players, "sibling", HOME, NOW);
            lookups(database).save(lookup(HOME, VpnStatus.NO));

            assertThat(players.findLinkCandidates(player, List.of(HOME), LIMIT))
                .containsExactly(new LinkCandidate(sibling, true));
        }
    }

    @SqlContractTest
    void anUnknownAddressNeverMarksTheCandidateClean(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            String sibling = login(players, "sibling", HOME, NOW);
            lookups(database).save(lookup(HOME, VpnStatus.UNKNOWN));

            assertThat(players.findLinkCandidates(player, List.of(HOME), LIMIT))
                .containsExactly(LinkCandidate.unverified(sibling));
        }
    }

    @SqlContractTest
    void anUnverifiedLinkIsUpgradedOnceAnAddressIsClearedAndNeverDowngraded(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            String sibling = login(players, "sibling", HOME, NOW);
            players.link(player, players.findLinkCandidates(player, List.of(HOME), LIMIT), NOW);
            assertThat(cleanLinks(database)).isZero();

            lookups(database).save(lookup(HOME, VpnStatus.NO));
            List<LinkCandidate> upgrade = players.findLinkCandidates(player, List.of(HOME), LIMIT);
            assertThat(upgrade).containsExactly(new LinkCandidate(sibling, true));
            assertThat(players.link(player, upgrade, NOW)).isZero();
            assertThat(cleanLinks(database)).isEqualTo(2);

            lookups(database).save(lookup(HOME, VpnStatus.YES));
            players.linkUnverified(player, List.of(sibling), NOW);
            assertThat(players.findLinkCandidates(player, List.of(HOME), LIMIT)).isEmpty();
            assertThat(cleanLinks(database)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void addressSharesMarkCrowdedAddressesAndCarryTheVpnStatus(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            login(players, "player", VPN, proxy(), NOW);
            login(players, "player", OFFICE, NOW);
            login(players, "sibling", HOME, NOW);
            login(players, "parent", HOME, NOW);
            lookups(database).save(lookup(OFFICE, VpnStatus.NO));

            assertThat(players.addressShares(player, 3)).containsExactly(
                new AddressShare(VPN, false, VpnStatus.YES),
                new AddressShare(HOME, false, VpnStatus.UNKNOWN),
                new AddressShare(OFFICE, false, VpnStatus.NO));
            assertThat(players.addressShares(player, 2)).containsExactly(
                new AddressShare(VPN, false, VpnStatus.YES),
                new AddressShare(HOME, true, VpnStatus.UNKNOWN),
                new AddressShare(OFFICE, false, VpnStatus.NO));
        }
    }

    @SqlContractTest
    void recentPlayersAreCountedByTheAddressTheyUsedLast(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            login(players, "long-gone", HOME, NOW.minusSeconds(3600));
            login(players, "at-home", HOME, NOW);
            login(players, "sibling", HOME, NOW);
            login(players, "moved-on", HOME, NOW);
            login(players, "moved-on", OFFICE, NOW.plusSeconds(1));

            assertThat(players.recentAddresses(NOW, 3)).isEqualTo(new RecentAddresses(3, 2));
            assertThat(players.recentAddresses(NOW, 4)).isEqualTo(new RecentAddresses(3, 0));
        }
    }

    @SqlContractTest
    void aLinkedBanAppliesUpToTheLimitOfTheSharedAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            PlayerRepository players = repositories.players();
            String player = login(players, "player", HOME, NOW);
            Punishment ban = altBlockingBan(repositories, login(players, "banned", HOME, NOW));
            login(players, "third", HOME, NOW);
            lookups(database).save(lookup(HOME, VpnStatus.NO));
            players.link(player, players.findLinkCandidates(player, List.of(HOME), LIMIT), NOW);

            assertThat(repositories.punishments().findActiveAltBlockingBansAmongLinked(player, 3, NOW))
                .extracting(found -> found.punishment().getId()).containsExactly(ban.getId());
            assertThat(repositories.punishments().findActiveAltBlockingBansAmongLinked(player, 2, NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void aBanAtTheLoginAddressCountsTheJoiningPlayerOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            PlayerRepository players = repositories.players();
            PunishmentRepository punishments = repositories.punishments();
            String known = login(players, "known", HOME, NOW);
            Punishment ban = altBlockingBan(repositories, login(players, "banned", HOME, NOW));
            login(players, "third", HOME, NOW);
            lookups(database).save(lookup(HOME, VpnStatus.NO));

            assertThat(punishments.findActiveAltBlockingBansAtAddress(HOME, known, 3, NOW))
                .extracting(found -> found.punishment().getId()).containsExactly(ban.getId());
            assertThat(punishments.findActiveAltBlockingBansAtAddress(HOME, known, 2, NOW)).isEmpty();
            assertThat(punishments.findActiveAltBlockingBansAtAddress(HOME, null, 4, NOW))
                .extracting(found -> found.punishment().getId()).containsExactly(ban.getId());
            assertThat(punishments.findActiveAltBlockingBansAtAddress(HOME, null, 3, NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void aLookupVerdictTakesPrecedenceOverAnEarlierProxyFlag(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", VPN, proxy(), NOW);
            login(players, "player", OFFICE, proxy(), NOW);
            String sibling = login(players, "sibling", VPN, NOW);
            lookups(database).save(lookup(VPN, VpnStatus.NO));

            assertThat(players.addressShares(player, 2)).containsExactly(
                new AddressShare(VPN, false, VpnStatus.NO),
                new AddressShare(OFFICE, false, VpnStatus.YES));
            assertThat(players.findLinkCandidates(player, List.of(VPN), LIMIT))
                .containsExactly(new LinkCandidate(sibling, true));
        }
    }

    @SqlContractTest
    void playerIdsByAddressAreBoundedAndOrdered(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            List<String> ids = Stream.of("a", "b", "c").map(name -> login(players, name, HOME, NOW)).sorted().toList();

            assertThat(players.findPlayerIdsByAddress(HOME, 2)).containsExactlyElementsOf(ids.subList(0, 2));
            assertThat(players.findPlayerIdsByAddress("not an address", 2)).isEmpty();
        }
    }

    @SqlContractTest
    void candidatesAreUniqueSortedAndBounded(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String player = login(players, "player", HOME, NOW);
            login(players, "player", OFFICE, NOW);
            List<String> others = Stream.of("a", "b", "c").map(name -> {
                String id = login(players, name, HOME, NOW);
                login(players, name, OFFICE, NOW);
                return id;
            }).sorted().toList();

            assertThat(players.findLinkCandidates(player, List.of(HOME, OFFICE), LIMIT)).extracting(LinkCandidate::playerId)
                .containsExactlyElementsOf(others);
            assertThat(players.findLinkCandidates(player, List.of(HOME, OFFICE), 2)).extracting(LinkCandidate::playerId)
                .containsExactlyElementsOf(others.subList(0, 2));
        }
    }

    @SqlContractTest
    void linkingIsSymmetricAndLeavesNoCandidateInEitherDirection(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String first = login(players, "first", HOME, NOW);
            String second = login(players, "second", HOME, NOW);

            assertThat(players.linkUnverified(first, List.of(second), NOW)).isEqualTo(1);

            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isEqualTo(2);
            assertThat(players.findLinkCandidates(first, List.of(HOME), LIMIT)).isEmpty();
            assertThat(players.findLinkCandidates(second, List.of(HOME), LIMIT)).isEmpty();
            Player linked = players.findByIds(List.of(second), PlayerParts.LINKS).getFirst();
            assertThat(linked.data().linkedAccountUuids()).containsExactly(PlayerFixtures.uuid("first").toString());
            assertThat(linked.data().lastLinkedUpdate()).isEqualTo(NOW);
        }
    }

    @SqlContractTest
    void relinkingChangesNoRow(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String first = login(players, "first", HOME, NOW);
            String second = login(players, "second", HOME, NOW);
            players.linkUnverified(first, List.of(second), NOW);

            assertThat(players.linkUnverified(second, List.of(first, second), NOW.plusSeconds(60))).isZero();

            assertThat(database.dsl().fetchCount(PLAYER_LINKS, PLAYER_LINKS.LINKED_AT.ne(NOW))).isZero();
            assertThat(database.dsl().fetchCount(PLAYERS, PLAYERS.LAST_LINKED_UPDATE_AT.ne(NOW))).isZero();
        }
    }

    @SqlContractTest
    void oppositeLinksRunningTogetherStoreOnePairWithoutFailing(DialectTarget target) throws Exception {
        RetryInjection retry = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retry)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String first = login(players, "first", HOME, NOW);
            String second = login(players, "second", HOME, NOW);

            List<Callable<Integer>> links = List.of(
                () -> players.linkUnverified(first, List.of(second), NOW),
                () -> players.linkUnverified(second, List.of(first), NOW));
            int newlyLinked = 0;
            try (var executor = Executors.newFixedThreadPool(links.size())) {
                for (Future<Integer> result : executor.invokeAll(links)) {
                    newlyLinked += result.get();
                }
            }

            assertThat(newlyLinked).isEqualTo(1);
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isEqualTo(2);
        }
    }

    private static Punishment altBlockingBan(PlayerRepositories repositories, String playerId) {
        Punishment ban = PlayerFixtures.punishment(2, ResolvedCategory.BAN, NOW, NOW, null);
        ban.data().setAltBlocking(true);
        return PlayerFixtures.insert(repositories.punishments(), playerId, ban);
    }

    private static JooqIpLookupRepository lookups(SqlTestDatabase database) {
        return new JooqIpLookupRepository(database.dsl(), database.unitOfWork(), database.upserts());
    }

    private static IpLookup lookup(String ip, VpnStatus vpn) {
        return new IpLookup(ip, IpLookupProvider.PROXYCHECK, new IpFacts("NL", null, null, vpn, false), NOW);
    }

    private static int cleanLinks(SqlTestDatabase database) {
        return database.dsl().fetchCount(PLAYER_LINKS, PLAYER_LINKS.SHARED_CLEAN_ADDRESS.isTrue());
    }
}
