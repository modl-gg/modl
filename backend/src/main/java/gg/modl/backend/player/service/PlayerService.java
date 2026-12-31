package gg.modl.backend.player.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.dto.response.PlayerDetailResponse;
import gg.modl.backend.player.dto.response.PlayerSearchResult;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerService {
    private final PlayerRepository playerRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PlayerNotes playerNotes;
    private final PunishmentQueryService punishmentQueryService;
    private final IssuerNameResolver issuerNameResolver;
    private final AccountLinkingService accountLinking;
    private final Clock clock;
    private static final int SEARCH_RESULT_LIMIT = 20;
    private static final int SEARCH_CANDIDATE_LIMIT = 100;
    private static final int RANK_EXACT_CURRENT_USERNAME = 0;
    private static final int RANK_EXACT_PAST_USERNAME = 1;
    private static final int RANK_PREFIX_CURRENT_USERNAME = 2;
    private static final int RANK_PREFIX_PAST_USERNAME = 3;
    private static final int RANK_CONTAINS_CURRENT_USERNAME = 4;
    private static final int RANK_CONTAINS_PAST_USERNAME = 5;
    private static final int RANK_NO_MATCH = Integer.MAX_VALUE;
    private static final int DETAIL_PUNISHMENT_CAP = 100;
    private static final int DETAIL_NOTE_CAP = 100;

    public List<PlayerSearchResult> searchPlayers(String searchTerm) {
        String normalizedSearch = searchTerm == null ? "" : searchTerm.trim();
        if (normalizedSearch.isEmpty()) {
            return List.of();
        }

        List<Player> players;
        String uuid = UuidUtils.dashed(normalizedSearch);
        if (uuid != null) {
            players = playerRepository.findByMinecraftUuid(uuid, PlayerParts.USERNAMES)
                .map(List::of)
                .orElseGet(List::of);
        } else {
            String normalizedSearchLower = normalizedSearch.toLowerCase(Locale.ROOT);
            players = playerRepository.search(normalizedSearch, SEARCH_CANDIDATE_LIMIT).stream()
                .sorted(Comparator
                    .comparingInt((Player player) -> computeMatchRank(player, normalizedSearchLower))
                    .thenComparing((Player a, Player b) -> Long.compare(getLastLoginMillis(b), getLastLoginMillis(a)))
                    .thenComparing(player -> player.getMinecraftUuid().toString()))
                .limit(SEARCH_RESULT_LIMIT)
                .toList();
        }
        if (players.isEmpty()) {
            return List.of();
        }

        Set<String> banHolders = playerRepository.findEnforcedBanHolders(
            players.stream().map(Player::getId).toList(), clock.instant());
        return players.stream()
            .map(player -> toPlayerSearchResult(player, banHolders.contains(player.getId())))
            .toList();
    }

    public Optional<Player> findBestByUsername(String username, PlayerParts... parts) {
        String normalizedUsername = username == null ? "" : username.trim();
        if (normalizedUsername.isEmpty()) {
            return Optional.empty();
        }
        return playerRepository.findByUsernameIgnoreCase(normalizedUsername, parts);
    }

    private PlayerSearchResult toPlayerSearchResult(Player player, boolean banned) {
        boolean online = player.data().isOnline();
        return new PlayerSearchResult(
            player.getMinecraftUuid().toString(),
            PlayerDataUtils.extractLatestUsername(player.getUsernames()),
            searchStatus(banned, online),
            online);
    }

    private String searchStatus(boolean banned, boolean online) {
        if (banned) {
            return "Banned";
        }
        return online ? "Online" : "Offline";
    }

    private int computeMatchRank(Player player, String normalizedSearchLower) {
        List<UsernameEntry> usernames = player.getUsernames();
        if (usernames == null || usernames.isEmpty()) {
            return RANK_NO_MATCH;
        }

        String currentUsername = usernames.get(usernames.size() - 1).username();
        if (equalsIgnoreCase(currentUsername, normalizedSearchLower)) {
            return RANK_EXACT_CURRENT_USERNAME;
        }

        for (int i = 0; i < usernames.size() - 1; i++) {
            if (equalsIgnoreCase(usernames.get(i).username(), normalizedSearchLower)) {
                return RANK_EXACT_PAST_USERNAME;
            }
        }

        if (startsWithIgnoreCase(currentUsername, normalizedSearchLower)) {
            return RANK_PREFIX_CURRENT_USERNAME;
        }

        for (int i = 0; i < usernames.size() - 1; i++) {
            if (startsWithIgnoreCase(usernames.get(i).username(), normalizedSearchLower)) {
                return RANK_PREFIX_PAST_USERNAME;
            }
        }

        if (containsIgnoreCase(currentUsername, normalizedSearchLower)) {
            return RANK_CONTAINS_CURRENT_USERNAME;
        }

        for (int i = 0; i < usernames.size() - 1; i++) {
            if (containsIgnoreCase(usernames.get(i).username(), normalizedSearchLower)) {
                return RANK_CONTAINS_PAST_USERNAME;
            }
        }

        return RANK_NO_MATCH;
    }

    private boolean equalsIgnoreCase(String value, String normalizedSearchLower) {
        return value != null && value.toLowerCase(Locale.ROOT).equals(normalizedSearchLower);
    }

    private boolean startsWithIgnoreCase(String value, String normalizedSearchLower) {
        return value != null && value.toLowerCase(Locale.ROOT).startsWith(normalizedSearchLower);
    }

    private boolean containsIgnoreCase(String value, String normalizedSearchLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(normalizedSearchLower);
    }

    private long getLastLoginMillis(Player player) {
        Instant lastLogin = player.data().lastLogin();
        return lastLogin != null ? lastLogin.toEpochMilli() : Long.MIN_VALUE;
    }

    public PlayerDetailResponse getPlayerDetails(Server server, UUID minecraftUuid) {
        Player player = playerRepository.findByMinecraftUuid(minecraftUuid.toString(), PlayerParts.values())
            .orElseThrow(PlayerService::playerNotFound);
        return buildPlayerDetailResponse(server, player);
    }

    private PlayerDetailResponse buildPlayerDetailResponse(Server server, Player player) {
        PlayerStatusCalculator.PlayerStatus status = statusCalculator.calculateStatus(server, player.getPunishments());

        List<PunishmentResponse> punishmentResponses = capPunishments(
            punishmentQueryService.getPlayerPunishmentResponses(server, player));

        Set<String> crowdedAddresses = accountLinking.crowdedAddresses(player.getId());
        List<IPEntry> sanitizedIps = player.getIpAddresses().stream()
            .map(ip -> withoutAddress(ip, crowdedAddresses.contains(ip.getIpAddress())))
            .toList();
        IPEntry latestIp = sanitizedIps.isEmpty() ? null : sanitizedIps.getLast();

        Instant now = clock.instant();
        double playtimeHours = player.data().playtimeSecondsAt(now) / 3600.0;

        return new PlayerDetailResponse(
            player.getId(),
            player.getMinecraftUuid().toString(),
            player.getUsernames(),
            issuerNameResolver.withIssuerNames(server, newestNotes(player.getNotes())),
            sanitizedIps,
            punishmentResponses,
            dataWithFirstSeen(player, now),
            status.social().displayName(),
            status.gameplay().displayName(),
            status.socialPoints(),
            status.gameplayPoints(),
            latestIp,
            player.data().lastServer(),
            playtimeHours
        );
    }

    @Nullable
    private Map<String, Object> dataWithFirstSeen(Player player, Instant now) {
        Map<String, Object> data = player.data().asMapAt(now);
        Instant firstSeen = playerRepository.firstSeenAt(player.getId()).orElse(null);
        if (firstSeen == null) {
            return data;
        }
        Map<String, Object> shown = data == null ? new LinkedHashMap<>() : new LinkedHashMap<>(data);
        shown.put(PlayerDataKeys.FIRST_JOIN, firstSeen);
        return shown;
    }

    private static IPEntry withoutAddress(IPEntry ip, boolean crowded) {
        return IPEntry.builder()
            .ipAddress(null)
            .country(ip.getCountry())
            .region(ip.getRegion())
            .asn(ip.getAsn())
            .proxy(ip.isProxy())
            .vpnStatus(ip.getVpnStatus())
            .hosting(ip.isHosting())
            .crowded(crowded)
            .firstLogin(ip.getFirstLogin())
            .lastLogin(ip.getLastLogin())
            .loginCount(ip.getLoginCount())
            .build();
    }

    private List<PunishmentResponse> capPunishments(List<PunishmentResponse> punishments) {
        if (punishments.size() <= DETAIL_PUNISHMENT_CAP) {
            return punishments;
        }
        List<PunishmentResponse> active = new ArrayList<>();
        List<PunishmentResponse> inactive = new ArrayList<>();
        for (PunishmentResponse punishment : punishments) {
            (punishment.active() ? active : inactive).add(punishment);
        }
        inactive.sort(Comparator.comparing(PunishmentResponse::issued, Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        List<PunishmentResponse> capped = new ArrayList<>(active);
        for (PunishmentResponse punishment : inactive) {
            if (capped.size() >= DETAIL_PUNISHMENT_CAP) {
                break;
            }
            capped.add(punishment);
        }
        return capped;
    }

    private static List<NoteEntry> newestNotes(List<NoteEntry> notes) {
        return notes.stream()
            .sorted(Comparator.comparing(NoteEntry::getDate, Comparator.nullsLast(Comparator.reverseOrder())))
            .limit(DETAIL_NOTE_CAP)
            .toList();
    }

    public void addNote(Server server, UUID minecraftUuid, String text, String issuerName, @Nullable String issuerId) {
        Player player = playerRepository.findByMinecraftUuid(minecraftUuid.toString())
            .orElseThrow(PlayerService::playerNotFound);
        playerNotes.add(server, player, NoteEntry.builder()
            .id(EntityIds.next())
            .text(text)
            .kind(PlayerNoteKind.NOTE)
            .date(clock.instant())
            .issuerName(issuerName)
            .issuerId(issuerId)
            .build());
    }

    private static ResourceNotFoundException playerNotFound() {
        return new ResourceNotFoundException("Player not found");
    }
}
