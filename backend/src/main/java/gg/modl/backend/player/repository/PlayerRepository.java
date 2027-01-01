package gg.modl.backend.player.repository;

import gg.modl.backend.player.address.AddressShare;
import gg.modl.backend.player.address.AddressSharers;
import gg.modl.backend.player.address.IpGeo;
import gg.modl.backend.player.address.IpHistoryKey;
import gg.modl.backend.player.address.IpPruneBatch;
import gg.modl.backend.player.address.LinkCandidate;
import gg.modl.backend.player.address.RecentAddresses;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.notification.PlayerNotification;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface PlayerRepository {
    Optional<Player> findByMinecraftUuid(String uuid, PlayerParts... parts);

    Optional<String> findIdByMinecraftUuid(String minecraftUuid);

    List<Player> findByMinecraftUuids(Collection<String> uuids, PlayerParts... parts);

    List<Player> findByIds(Collection<String> playerIds, PlayerParts... parts);

    Optional<Player> findByUsernameIgnoreCase(String username, PlayerParts... parts);

    Optional<Instant> firstSeenAt(String playerId);

    AddressSharers findRecentByIps(Collection<String> ips, @Nullable String excludedPlayerId, int limit);

    List<Player> findOnline(@Nullable String afterPlayerId, int limit, PlayerParts... parts);

    Map<String, String> findOrCreateIdsByMinecraftUuid(Map<String, String> usernameByUuid, Instant now);

    LoginRecord recordLogin(LoginUpdate update);

    int updateIpGeoForAddress(String ip, IpGeo geo);

    boolean updateLastServer(String uuid, String serverName);

    void addNote(String playerId, NoteEntry note);

    PlayerNotePage newestNotes(String playerId, @Nullable PlayerNoteCursor after, int limit);

    List<AddressShare> addressShares(String playerId, int sharedAccountLimit);

    RecentAddresses recentAddresses(Instant since, int sharedAccountLimit);

    List<LinkCandidate> findLinkCandidates(String playerId, Collection<String> addresses, int limit);

    List<String> findPlayerIdsByAddress(String ip, int limit);

    int link(String playerId, Collection<LinkCandidate> candidates, Instant now);

    int linkUnverified(String playerId, Collection<String> linkedPlayerIds, Instant now);

    void addNotification(String playerId, PlayerNotification notification);

    int acknowledgeNotifications(String playerId, Collection<String> ids);

    Map<String, List<PlayerNotification>> findNotifications(Collection<String> playerIds);

    List<Player> search(String term, int limit);

    boolean markOffline(String uuid, @Nullable Instant sessionStartedAt, Instant now);

    boolean withdrawRefusedLogin(String playerId, Instant loggedInAt);

    Set<String> findAllOnlineUuids();

    boolean hasSessionChanges(SessionReport report);

    Set<String> reconcileSessions(SessionReport report);

    Set<String> findEnforcedBanHolders(Collection<String> playerIds, Instant now);

    Map<String, ActiveCounts> countActiveByPlayer(Collection<String> playerIds, Instant now);

    IpPruneBatch pruneIpsUnseenSince(Instant cutoff, Instant now, @Nullable IpHistoryKey after, int batchSize);
}
