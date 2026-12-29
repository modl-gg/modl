package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerDataUtils;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpeakerDirectory {
    private final PlayerRepository players;
    private final UnitOfWork unitOfWork;

    public Optional<Speaker> find(String minecraftUuid) {
        return unitOfWork.read(() -> players.findByMinecraftUuid(minecraftUuid, PlayerParts.USERNAMES)).flatMap(SpeakerDirectory::speakerOf);
    }

    private static Optional<Speaker> speakerOf(Player player) {
        String username = PlayerDataUtils.extractLatestUsername(player.getUsernames());
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new Speaker(player.getId(), UuidUtils.normalize(player.getMinecraftUuid().toString()), username));
    }
}
