package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.log.repository.VoiceLogRepository;
import gg.modl.backend.log.repository.VoiceLogRow;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.voice.service.LiveVoiceRecords;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PlayerLiveVoiceRecords implements LiveVoiceRecords {
    static final int PAGE_SIZE = 500;

    private final PlayerRepository players;
    private final VoiceLogRepository logs;
    private final LiveWatchRepository watches;
    private final UnitOfWork unitOfWork;

    @Override
    public Exported export(String playerUuid) {
        return idOf(playerUuid)
            .map(playerId -> new Exported(entriesOf(playerId), unitOfWork.read(() -> watches.find(playerId)).stream()
                .map(watch -> new WatchEntry(watch.reason(), watch.addedAt().toString(), watch.expiresAt().toString()))
                .toList()))
            .orElse(Exported.NOTHING);
    }

    @Override
    public Purged purge(String playerUuid) {
        return idOf(playerUuid)
            .map(playerId -> new Purged(deleteLogs(playerId), unitOfWork.write(() -> watches.remove(playerId)) ? 1 : 0))
            .orElse(Purged.NOTHING);
    }

    private Optional<String> idOf(String playerUuid) {
        return unitOfWork.read(() -> players.findIdByMinecraftUuid(UuidUtils.normalize(playerUuid)));
    }

    private List<LogEntry> entriesOf(String playerId) {
        List<LogEntry> entries = new ArrayList<>();
        long after = Long.MIN_VALUE;
        List<VoiceLogRow> page;
        do {
            long from = after;
            page = unitOfWork.read(() -> logs.findByPlayerAfter(playerId, from, PAGE_SIZE));
            for (VoiceLogRow row : page) {
                entries.add(new LogEntry(row.kind().name().toLowerCase(Locale.ROOT), row.serverName(), row.startedAt().toString(),
                    row.endedAt().toString(), row.text(), row.segmentClipId()));
                after = row.id();
            }
        } while (page.size() == PAGE_SIZE);
        return entries;
    }

    private int deleteLogs(String playerId) {
        int total = 0;
        int deleted;
        do {
            deleted = unitOfWork.write(() -> logs.deleteByPlayer(playerId, PAGE_SIZE));
            total += deleted;
        } while (deleted == PAGE_SIZE);
        return total;
    }
}
