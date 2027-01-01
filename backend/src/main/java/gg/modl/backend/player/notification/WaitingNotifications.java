package gg.modl.backend.player.notification;

import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.settings.StaffNoteSettingsService;
import gg.modl.backend.server.data.Server;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WaitingNotifications {
    public static final String COUNT = "count";
    private static final String COUNT_LINE_PREFIX = "more-than-";

    private final PlayerRepository playerRepository;
    private final PlayerNotificationLinks links;
    private final StaffNoteSettingsService settings;

    public List<PlayerNotificationView> forDelivery(Server server, Map<String, String> uuidsByPlayerId) {
        Map<String, List<PlayerNotification>> waiting = playerRepository.findNotifications(uuidsByPlayerId.keySet());
        if (waiting.isEmpty()) {
            return List.of();
        }
        int warningsShown = settings.get(server).getWarningsOnJoin();
        List<PlayerNotificationView> delivered = new ArrayList<>();
        uuidsByPlayerId.forEach((playerId, uuid) -> newest(waiting.getOrDefault(playerId, List.of()), warningsShown)
            .forEach(notification -> delivered.add(links.forDelivery(notification, uuid))));
        return delivered;
    }

    public int acknowledge(String playerId, List<String> ids) {
        List<String> acknowledged = new ArrayList<>(ids);
        if (ids.stream().anyMatch(id -> id.startsWith(COUNT_LINE_PREFIX))) {
            acknowledged.addAll(countedBy(ids, warningsIn(
                playerRepository.findNotifications(List.of(playerId)).getOrDefault(playerId, List.of()))));
        }
        return playerRepository.acknowledgeNotifications(playerId, acknowledged);
    }

    private static List<PlayerNotification> newest(List<PlayerNotification> waiting, int warningsShown) {
        List<PlayerNotification> warnings = warningsIn(waiting);
        int leftOut = warnings.size() - warningsShown;
        if (leftOut <= 0) {
            return waiting;
        }
        PlayerNotification newest = warnings.getLast();
        List<PlayerNotification> delivered = new ArrayList<>(waiting);
        delivered.add(delivered.indexOf(newest) + 1, countLine(leftOut, warnings.get(leftOut - 1), newest));
        delivered.removeAll(warnings.subList(0, leftOut));
        return delivered;
    }

    private static PlayerNotification countLine(int leftOut, PlayerNotification newestLeftOut, PlayerNotification newest) {
        return new PlayerNotification(countLineId(newestLeftOut), PlayerNotificationType.MORE_WARNINGS.name(),
            "You have " + leftOut + " more " + (leftOut == 1 ? "warning" : "warnings") + ".", Map.of(COUNT, leftOut),
            newest.createdAt());
    }

    private static List<String> countedBy(List<String> ids, List<PlayerNotification> warnings) {
        int counted = IntStream.range(0, warnings.size())
            .filter(index -> ids.contains(countLineId(warnings.get(index))))
            .map(index -> index + 1)
            .max()
            .orElse(0);
        return warnings.subList(0, counted).stream().map(PlayerNotification::id).toList();
    }

    private static String countLineId(PlayerNotification newestLeftOut) {
        return COUNT_LINE_PREFIX + newestLeftOut.id();
    }

    private static List<PlayerNotification> warningsIn(List<PlayerNotification> waiting) {
        return waiting.stream().filter(notification -> notification.type().equals(PlayerNotificationType.PLAYER_WARNING.name())).toList();
    }
}
