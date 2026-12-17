package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.util.PaginationHelper;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.PlayerService;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.LinkedAccountsResult;
import gg.modl.backend.player.dto.response.PlayerAccountView;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerLookupView;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.AddressSharers;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerLookupService {
    private static final int IP_RELATED_LIMIT = 20;
    private static final int STORED_LINK_LIMIT = 1000;
    private static final int RECENT_PUNISHMENT_LIMIT = 5;
    private static final PlayerParts[] PROFILE_PARTS = PlayerParts.values();
    private static final PlayerParts[] LOOKUP_PARTS = {PlayerParts.USERNAMES, PlayerParts.PUNISHMENTS};

    private final PlayerRepository playerRepository;
    private final TicketRepository ticketRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final MojangApiService mojangApiService;
    private final PlayerStatusCalculator statusCalculator;
    private final IssuerNameResolver issuerNameResolver;
    private final PlayerService playerService;
    private final AccountLinkingService accountLinkingService;
    private final PublicUrls publicUrls;
    private final PlayerNotificationLinks notificationLinks;
    private final MinecraftPunishmentViews punishmentViews;
    private final Clock clock;

    public PlayerProfileResult getPlayerByUuid(Server server, String uuid, @Nullable Integer punishmentLimit, @Nullable Integer noteLimit) {
        Player player = findPlayerByUuid(uuid, PROFILE_PARTS).orElse(null);
        if (player == null) {
            return new PlayerProfileResult.NotFound("Player not found");
        }

        PunishmentTypeLookup punishmentTypes = PunishmentTypeLookup.of(server, punishmentTypeService);
        return new PlayerProfileResult.Found(toPlayerProfile(server, player, punishmentTypes, punishmentLimit, noteLimit));
    }

    public PlayerFetchResult getPlayerByMinecraftUuid(Server server, String minecraftUuid, boolean queryMojang) {
        if (minecraftUuid == null || minecraftUuid.isBlank()) {
            return new PlayerFetchResult.InvalidRequest("minecraftUuid parameter required");
        }

        Player player = findPlayerByUuid(minecraftUuid, PROFILE_PARTS).orElse(null);
        if (player == null && queryMojang) {
            Optional<MojangApiService.MojangProfile> profile = mojangApiService.lookupByUuid(minecraftUuid);
            if (profile.isPresent()) {
                return new PlayerFetchResult.Found("Player found via Mojang", toMojangProfile(profile.get()));
            }
        }

        if (player == null) {
            return new PlayerFetchResult.NotFound("Player not found");
        }

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        return new PlayerFetchResult.Found("Player found", toPlayerProfile(server, player, types));
    }

    public PlayerFetchResult getPlayerByUsername(Server server, String username, boolean queryMojang) {
        Player player = findByUsername(server, username, PROFILE_PARTS).orElse(null);
        if (player == null && queryMojang) {
            Optional<MojangApiService.MojangProfile> profile = mojangApiService.lookupByUsername(username);
            if (profile.isPresent()) {
                return new PlayerFetchResult.Found("Player found via Mojang", toMojangProfile(profile.get()));
            }
        }

        if (player == null) {
            return new PlayerFetchResult.NotFound("Player not found");
        }

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        return new PlayerFetchResult.Found("Player found", toPlayerProfile(server, player, types));
    }

    public PlayerLookupResult lookupPlayer(Server server, String query, boolean shouldQueryMojang) {
        boolean isUuid = looksLikeUuid(query);
        Player player = isUuid
                        ? findPlayerByUuid(query, LOOKUP_PARTS).orElse(null)
                        : findByUsername(server, query, LOOKUP_PARTS).orElse(null);

        if (player == null && shouldQueryMojang) {
            Optional<MojangApiService.MojangProfile> profile = isUuid
                                                               ? mojangApiService.lookupByUuid(query)
                                                               : mojangApiService.lookupByUsername(query);
            if (profile.isPresent()) {
                MojangApiService.MojangProfile mojangProfile = profile.get();
                return new PlayerLookupResult.Found("Player found via Mojang",
                    PlayerLookupView.unknown(mojangProfile.uuid().toString(), mojangProfile.name()));
            }
        }

        if (player == null) {
            return new PlayerLookupResult.NotFound("Player not found");
        }

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        return new PlayerLookupResult.Found("Player found", buildLookupResponse(server, player, types));
    }

    public PlayerProfileResult lookupProfile(Server server, String query, boolean shouldQueryMojang, @Nullable Integer punishmentLimit, @Nullable Integer noteLimit) {
        boolean isUuid = looksLikeUuid(query);
        Player player = isUuid
                        ? findPlayerByUuid(query, PROFILE_PARTS).orElse(null)
                        : findByUsername(server, query, PROFILE_PARTS).orElse(null);

        if (player == null && shouldQueryMojang) {
            Optional<MojangApiService.MojangProfile> mojangProfile = isUuid
                                                                     ? mojangApiService.lookupByUuid(query)
                                                                     : mojangApiService.lookupByUsername(query);
            if (mojangProfile.isPresent()) {
                Player mojangPlayer = findPlayerByUuid(mojangProfile.get().uuid().toString(), PROFILE_PARTS).orElse(null);
                if (mojangPlayer != null) {
                    player = mojangPlayer;
                }
            }
        }

        if (player == null) {
            return new PlayerProfileResult.NotFound("Player not found");
        }

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        return new PlayerProfileResult.Found(toPlayerProfile(server, player, types, punishmentLimit, noteLimit));
    }

    PlayerAccountView toPlayerProfile(Server server, Player player, PunishmentTypeLookup punishmentTypes) {
        return toPlayerProfile(server, player, punishmentTypes, null, null);
    }

    PlayerAccountView toPlayerProfile(Server server, Player player, PunishmentTypeLookup punishmentTypes, @Nullable Integer punishmentLimit, @Nullable Integer noteLimit) {
        return toPlayerProfile(server, player, punishmentTypes, punishmentLimit, noteLimit,
            issuerNameResolver.resolveForPlayerProfiles(server, List.of(player)));
    }

    PlayerAccountView toPlayerProfile(Server server, Player player, PunishmentTypeLookup punishmentTypes, @Nullable Integer punishmentLimit, @Nullable Integer noteLimit, Map<String, String> resolvedIssuers) {
        List<PlayerAccountView.Username> usernames = safeUsernames(player).stream()
            .map(username -> new PlayerAccountView.Username(username.username(), username.date()))
            .toList();

        List<NoteEntry> allNotes = safeNotes(player);
        List<NoteEntry> limitedNotes = limitNewestFirst(allNotes, noteLimit,
            Comparator.comparing(NoteEntry::getDate, Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        List<PlayerNoteView> notes = IssuerNameResolver.withIssuerNames(limitedNotes, resolvedIssuers).stream()
            .map(PlayerNoteView::of)
            .toList();

        List<PlayerAccountView.Address> ipAddresses = safeIpAddresses(player).stream()
            .map(PlayerLookupService::toAddress)
            .toList();

        List<Punishment> allPunishments = safePunishments(player);
        List<Punishment> limitedPunishments = limitNewestFirst(allPunishments, punishmentLimit,
            Comparator.comparing(Punishment::getIssued, Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        List<PunishmentView> punishments = limitedPunishments.stream()
            .map(punishment -> punishmentViews.of(punishment, punishmentTypes, resolvedIssuers))
            .toList();

        List<Map<String, Object>> pendingNotifications = player.data().pendingNotifications().stream()
            .map(notificationLinks::forDelivery)
            .toList();

        return new PlayerAccountView(
            player.getId(),
            player.getMinecraftUuid().toString(),
            usernames,
            notes,
            ipAddresses,
            punishments,
            pendingNotifications,
            withDeliveredNotifications(player.data().asMapAt(clock.instant()), pendingNotifications),
            punishmentLimit != null ? allPunishments.size() : null,
            noteLimit != null ? allNotes.size() : null);
    }

    private static PlayerAccountView.Address toAddress(IPEntry ip) {
        return new PlayerAccountView.Address(
            ip.getCountry(),
            ip.getRegion(),
            ip.getAsn(),
            ip.isProxy(),
            ip.isHosting(),
            ip.getFirstLogin(),
            ip.getFirstLogin() != null ? List.of(ip.lastSeen()) : List.of(),
            ip.getLastLogin(),
            ip.getLoginCount());
    }

    private PlayerLookupView buildLookupResponse(Server server, Player player, PunishmentTypeLookup types) {
        List<UsernameEntry> usernames = safeUsernames(player);
        String currentUsername = PlayerDataUtils.extractLatestUsername(usernames);
        List<String> previousUsernames = usernames.stream()
            .limit(Math.max(0, usernames.size() - 1))
            .map(UsernameEntry::username)
            .toList();

        Instant firstSeen = firstSeen(usernames, player.data().firstJoin());
        Instant lastSeen = lastSeen(usernames, player.data().lastLogin(), player.data().lastLogout());
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server, player.getPunishments());

        int totalPunishments = player.getPunishments().size();
        int activePunishments = (int) player.getPunishments()
            .stream()
            .filter(statusCalculator::isPunishmentActive)
            .count();

        int bans = 0;
        int mutes = 0;
        int kicks = 0;
        int warnings = 0;
        for (Punishment punishment : player.getPunishments()) {
            PunishmentType type = types.live(punishment.getTypeOrdinal());
            if (type != null && type.isKick()) {
                kicks++;
                continue;
            }
            ResolvedCategory category = statusCalculator.getEffectiveCategory(punishment);
            if (category == ResolvedCategory.BAN) {
                bans++;
            } else if (category == ResolvedCategory.MUTE) {
                mutes++;
            } else {
                warnings++;
            }
        }

        List<PlayerLookupView.RecentPunishment> recentPunishments = player.getPunishments()
            .stream()
            .sorted(Comparator.comparing(Punishment::getIssued, Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
                .thenComparing(Punishment::getId))
            .limit(RECENT_PUNISHMENT_LIMIT)
            .map(punishment -> new PlayerLookupView.RecentPunishment(
                punishment.getId(),
                types.name(punishment.getTypeOrdinal()),
                PunishmentMapper.issuerLabel(punishment, resolvedIssuers),
                punishment.getIssued(),
                statusCalculator.getEffectiveExpiry(punishment),
                statusCalculator.isPunishmentActive(punishment)))
            .toList();

        return new PlayerLookupView(
            player.getMinecraftUuid().toString(),
            currentUsername,
            previousUsernames,
            firstSeen,
            lastSeen,
            player.data().isOnline(),
            new PlayerLookupView.PunishmentStats(totalPunishments, activePunishments, bans, mutes, kicks, warnings),
            recentPunishments,
            playerTickets(player),
            publicUrls.playerProfile(player.getMinecraftUuid().toString()));
    }

    private List<PlayerLookupView.RecentTicket> playerTickets(Player player) {
        return ticketRepository.findByPlayer(player.getMinecraftUuid().toString()).stream()
            .map(PlayerLookupService::toLookupTicket)
            .toList();
    }

    private static PlayerLookupView.RecentTicket toLookupTicket(Ticket ticket) {
        return new PlayerLookupView.RecentTicket(
            ticket.getId(),
            ticket.getSubject(),
            ticket.getType().getId(),
            ticket.getStatus().getId(),
            ticket.getCreated(),
            ticket.getUpdatedAt());
    }

    private static PlayerAccountView toMojangProfile(MojangApiService.MojangProfile profile) {
        return PlayerAccountView.unknown(profile.uuid().toString(), profile.name());
    }

    private static @Nullable Map<String, Object> withDeliveredNotifications(@Nullable Map<String, Object> data,
                                                                         List<Map<String, Object>> delivered) {
        if (data == null || !data.containsKey(PlayerDataKeys.PENDING_NOTIFICATIONS)) {
            return data;
        }
        Map<String, Object> shown = new LinkedHashMap<>(data);
        shown.put(PlayerDataKeys.PENDING_NOTIFICATIONS, delivered);
        return shown;
    }

    private static @Nullable Instant firstSeen(List<UsernameEntry> usernames, @Nullable Instant firstJoin) {
        Instant firstNamed = usernames.isEmpty() ? null : usernames.getFirst().date();
        if (firstNamed == null) {
            return firstJoin;
        }
        return firstJoin != null && firstJoin.isBefore(firstNamed) ? firstJoin : firstNamed;
    }

    @Nullable
    private static Instant lastSeen(List<UsernameEntry> usernames, @Nullable Instant lastLogin, @Nullable Instant lastLogout) {
        if (lastLogin == null && lastLogout == null) {
            return usernames.isEmpty() ? null : usernames.getLast().date();
        }
        if (lastLogin == null) {
            return lastLogout;
        }
        return lastLogout != null && lastLogout.isAfter(lastLogin) ? lastLogout : lastLogin;
    }

    private Optional<Player> findPlayerByUuid(String uuid, PlayerParts... parts) {
        return playerRepository.findByMinecraftUuid(UuidUtils.normalize(uuid), parts);
    }

    private Optional<Player> findByUsername(Server server, String username, PlayerParts... parts) {
        return playerService.findBestByUsername(server, username, parts);
    }

    private boolean looksLikeUuid(String query) {
        return query.contains("-") && query.length() == 36;
    }

    private List<UsernameEntry> safeUsernames(Player player) {
        return player.getUsernames() != null ? player.getUsernames() : List.of();
    }

    private List<NoteEntry> safeNotes(Player player) {
        return player.getNotes() != null ? player.getNotes() : List.of();
    }

    private List<Punishment> safePunishments(Player player) {
        return player.getPunishments() != null ? player.getPunishments() : List.of();
    }

    private List<IPEntry> safeIpAddresses(Player player) {
        return player.getIpAddresses() != null ? player.getIpAddresses() : List.of();
    }

    private <T> List<T> limitNewestFirst(List<T> values, @Nullable Integer limit, Comparator<? super T> newestFirst) {
        if (limit == null) {
            return values;
        }
        return values.stream()
            .sorted(newestFirst)
            .limit(Math.max(0, limit))
            .toList();
    }


    public LinkedAccountsResult getLinkedAccounts(Server server, String uuid, @Nullable Integer page, @Nullable Integer limit) {
        Player player = findPlayerByUuid(uuid, PlayerParts.LINKS).orElse(null);
        if (player == null) {
            return new LinkedAccountsResult.NotFound("Player not found");
        }

        List<String> linkable = accountLinkingService.linkableAddresses(player.getId());
        AddressSharers sharers = linkable.isEmpty()
            ? new AddressSharers(List.of(), false)
            : playerRepository.findRecentByIps(linkable, player.getId(), IP_RELATED_LIMIT);
        List<String> relatedIds = relatedPlayerIds(player, sharers);
        if (page == null || limit == null) {
            return new LinkedAccountsResult.Found(toProfiles(server, relatedIds), null, null, null, sharers.truncated());
        }

        PaginationHelper.PageResult<String> result = PaginationHelper.paginate(relatedIds, page, limit);
        return new LinkedAccountsResult.Found(
            toProfiles(server, result.items()), result.totalCount(), result.page(), result.hasMore(), sharers.truncated());
    }

    private List<String> relatedPlayerIds(Player player, AddressSharers sharers) {
        Map<String, String> idsByUuid = new LinkedHashMap<>();
        sharers.players().forEach(related -> idsByUuid.put(related.getMinecraftUuid().toString(), related.getId()));

        List<String> storedOnly = player.data().linkedAccountUuids().stream()
            .filter(linkedUuid -> !idsByUuid.containsKey(linkedUuid))
            .limit(STORED_LINK_LIMIT)
            .toList();
        playerRepository.findByMinecraftUuids(storedOnly)
            .forEach(linked -> idsByUuid.put(linked.getMinecraftUuid().toString(), linked.getId()));
        return List.copyOf(idsByUuid.values());
    }

    private List<PlayerAccountView> toProfiles(Server server, List<String> playerIds) {
        if (playerIds.isEmpty()) {
            return List.of();
        }
        Map<String, Player> playersById = playerRepository.findByIds(playerIds, PROFILE_PARTS).stream()
            .collect(Collectors.toMap(Player::getId, Function.identity()));
        List<Player> players = playerIds.stream().filter(playersById::containsKey).map(playersById::get).toList();
        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPlayerProfiles(server, players);
        return players.stream()
            .map(linked -> toPlayerProfile(server, linked, types, null, null, resolvedIssuers))
            .toList();
    }
}
