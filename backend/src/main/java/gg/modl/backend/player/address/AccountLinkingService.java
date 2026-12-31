package gg.modl.backend.player.address;

import gg.modl.address.AddressScope;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.settings.PlayerAddressSettingsStore;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.ActiveCounts;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerDataUtils;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountLinkingService {
    static final int MAX_LINKS_PER_RUN = 1000;
    static final int MAX_LISTED_LINKS = 1000;
    static final Duration HIDDEN_ADDRESS_CHECK_INTERVAL = Duration.ofMinutes(10);
    static final Duration RECENT_PLAYERS = Duration.ofDays(7);

    private static final Comparator<Player> MOST_RECENTLY_SEEN_FIRST = Comparator
        .comparing((Player linked) -> linked.data().lastLogin(), Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
        .thenComparing(Player::getId);

    private final PlayerRepository playerRepository;
    private final PlayerAddressSettingsStore addressSettings;
    private final AddressForwardingMonitor forwardingMonitor;
    private final Clock clock;
    private final AtomicReference<Instant> lastHiddenAddressCheck = new AtomicReference<>(Instant.EPOCH);

    public List<LinkedAccountResponse> getLinkedAccounts(Server server, UUID playerUuid) {
        Player player = playerRepository.findByMinecraftUuid(playerUuid.toString(), PlayerParts.LINKS).orElse(null);
        if (player == null) {
            return List.of();
        }
        List<String> linkedUuids = player.data().linkedAccountUuids().stream().limit(MAX_LISTED_LINKS).toList();
        if (linkedUuids.isEmpty()) {
            return List.of();
        }
        List<Player> linkedPlayers = playerRepository.findByMinecraftUuids(linkedUuids).stream()
            .sorted(MOST_RECENTLY_SEEN_FIRST)
            .toList();
        Map<String, ActiveCounts> active = playerRepository.countActiveByPlayer(
            linkedPlayers.stream().map(Player::getId).toList(), clock.instant());
        return linkedPlayers.stream()
            .map(linked -> toResponse(linked, active.getOrDefault(linked.getId(), ActiveCounts.NONE)))
            .toList();
    }

    public LinkingResult findAndLinkAccounts(Server server, UUID playerUuid) {
        Player player = playerRepository.findByMinecraftUuid(playerUuid.toString()).orElse(null);
        if (player == null) {
            return new LinkingResult(false, "Player not found");
        }
        linkNewMatches(player.getId(), clock.instant());
        return new LinkingResult(true, "Linking complete");
    }

    public int linkNewMatches(String playerId, Instant now) {
        LinkableAddresses addresses = classifiedAddresses(playerId);
        if (addresses.crowdedSkipped()) {
            noticeHiddenAddresses(now);
        }
        if (addresses.usable().isEmpty()) {
            return 0;
        }
        List<LinkCandidate> candidates = playerRepository.findLinkCandidates(playerId, addresses.usable(), MAX_LINKS_PER_RUN);
        return candidates.isEmpty() ? 0 : playerRepository.link(playerId, candidates, now);
    }

    private void noticeHiddenAddresses(Instant now) {
        Instant previousCheck = lastHiddenAddressCheck.get();
        if (forwardingMonitor.hasNotice() || now.isBefore(previousCheck.plus(HIDDEN_ADDRESS_CHECK_INTERVAL))
            || !lastHiddenAddressCheck.compareAndSet(previousCheck, now)) {
            return;
        }
        int limit = addressSettings.current().effectiveSharedAccountLimit();
        if (playerRepository.recentAddresses(now.minus(RECENT_PLAYERS), limit).hidePlayers()) {
            forwardingMonitor.nearlyEveryoneSharesAddresses();
        }
    }

    public Set<String> crowdedAddresses(String playerId) {
        return playerRepository.addressShares(playerId, addressSettings.current().effectiveSharedAccountLimit()).stream()
            .filter(AddressShare::crowded)
            .map(AddressShare::ip)
            .collect(Collectors.toSet());
    }

    public List<String> linkableAddresses(String playerId) {
        return classifiedAddresses(playerId).usable();
    }

    public void linkAddressSharers(String ip, Instant now) {
        int limit = addressSettings.current().effectiveSharedAccountLimit();
        List<String> sharers = playerRepository.findPlayerIdsByAddress(ip, limit + 1);
        if (sharers.size() < 2 || sharers.size() > limit) {
            return;
        }
        sharers.forEach(playerId -> linkNewMatches(playerId, now));
    }

    private LinkableAddresses classifiedAddresses(String playerId) {
        int limit = addressSettings.current().effectiveSharedAccountLimit();
        List<String> usable = new ArrayList<>();
        boolean crowdedSkipped = false;
        for (AddressShare share : playerRepository.addressShares(playerId, limit)) {
            if (!AddressScope.isPublicLiteral(share.ip()) || share.vpn() == VpnStatus.YES) {
                continue;
            }
            if (share.crowded()) {
                crowdedSkipped = true;
                continue;
            }
            usable.add(share.ip());
        }
        return new LinkableAddresses(List.copyOf(usable), crowdedSkipped);
    }

    private record LinkableAddresses(List<String> usable, boolean crowdedSkipped) {
    }

    private static LinkedAccountResponse toResponse(Player player, ActiveCounts active) {
        return new LinkedAccountResponse(
            player.getMinecraftUuid().toString(),
            PlayerDataUtils.extractLatestUsername(player.getUsernames()),
            Math.toIntExact(active.bans()),
            Math.toIntExact(active.mutes()));
    }

    public record LinkingResult(boolean success, String message) {
    }
}
