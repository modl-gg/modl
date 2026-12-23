package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerDataUtils;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoicePlayerNames {
    private final PlayerRepository players;

    public Map<String, String> namesOf(Collection<String> uuids) {
        Map<String, String> names = new HashMap<>();
        if (uuids.isEmpty()) {
            return names;
        }
        for (Player player : players.findByMinecraftUuids(uuids.stream().distinct().toList(), PlayerParts.USERNAMES)) {
            String name = PlayerDataUtils.extractLatestUsername(player.getUsernames());
            if (name != null && !name.isBlank()) {
                names.put(UuidUtils.normalize(player.getMinecraftUuid().toString()), name);
            }
        }
        return names;
    }

    public String nameOf(String uuid, String fallback) {
        return namesOf(List.of(uuid)).getOrDefault(UuidUtils.normalize(uuid), fallback);
    }
}
