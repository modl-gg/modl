package gg.modl.backend.player.service;

import gg.modl.backend.player.config.IpHistoryPolicy;
import gg.modl.backend.player.repository.IpHistoryKey;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.retention.CursorDrain;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class IpHistoryRetentionTask implements RetentionTask {
    private final PlayerRepository playerRepository;
    private final IpHistoryPolicy ipHistory;
    private final CursorDrain<IpHistoryKey> drain;

    public IpHistoryRetentionTask(PlayerRepository playerRepository, IpHistoryPolicy ipHistory, TimedDrain retentionDrain) {
        this.playerRepository = playerRepository;
        this.ipHistory = ipHistory;
        this.drain = retentionDrain.byCursor();
    }

    @Override
    public String subject() {
        return "IP history entries";
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = ipHistory.cutoff(now);
        return drain.run((after, limit) -> playerRepository.pruneIpsUnseenSince(cutoff, now, after, limit));
    }
}
