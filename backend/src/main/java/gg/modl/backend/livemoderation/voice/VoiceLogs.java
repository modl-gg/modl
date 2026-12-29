package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.log.repository.VoiceLogKind;
import gg.modl.backend.log.repository.VoiceLogRepository;
import gg.modl.backend.log.repository.VoiceLogRow;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceLogs {
    static final int MAX_LISTED = 500;

    private final VoiceLogRepository logs;
    private final PlayerRepository players;
    private final VoiceClipRepository clips;
    private final Sequencer sequencer;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    void spoken(Speaker speaker, List<HeardSegment> heard) {
        List<VoiceLogRow> rows = heard.stream()
            .flatMap(segment -> segment.lines().stream().map(line -> new VoiceLogRow(sequencer.next(), speaker.playerId(),
                speaker.username(), segment.serverName(), VoiceLogKind.TRANSCRIPT, segment.startedAt().plusMillis(line.startMs()),
                segment.startedAt().plusMillis(line.endMs()),
                CappedText.of(StorableText.strip(line.text()), RequestValidationLimits.CHAT_LOG_MESSAGE_MAX_LENGTH), segment.clipId())))
            .toList();
        if (!rows.isEmpty()) {
            unitOfWork.write(() -> logs.insertAll(rows));
        }
    }

    void disruptive(List<DisruptiveMicrophone> microphones) {
        if (microphones.isEmpty()) {
            return;
        }
        Map<String, String> unnamed = new TreeMap<>();
        microphones.forEach(microphone -> unnamed.put(microphone.playerUuid(), microphone.username()));
        unitOfWork.write(() -> {
            Map<String, String> playerIds = players.findOrCreateIdsByMinecraftUuid(unnamed, clock.instant());
            logs.insertAll(microphones.stream()
                .map(microphone -> new VoiceLogRow(sequencer.next(), requiredId(playerIds, microphone.playerUuid()), microphone.username(),
                    microphone.serverName(), VoiceLogKind.DISRUPTIVE, microphone.startedAt(), microphone.endedAt(), null, null))
                .toList());
        });
    }

    public List<VoiceLogRow> recentOf(String minecraftUuid) {
        return unitOfWork.read(() -> players.findIdByMinecraftUuid(UuidUtils.normalize(minecraftUuid))
            .map(playerId -> withExistingClips(logs.findRecentByPlayer(playerId, MAX_LISTED)))
            .orElse(List.of()));
    }

    private List<VoiceLogRow> withExistingClips(List<VoiceLogRow> rows) {
        Set<String> clipIds = rows.stream().flatMap(row -> Stream.ofNullable(row.segmentClipId())).collect(Collectors.toUnmodifiableSet());
        Set<String> existing = clips.findByIds(clipIds).stream()
            .filter(VoiceClip::isComplete)
            .map(VoiceClip::id)
            .collect(Collectors.toUnmodifiableSet());
        return rows.stream()
            .map(row -> row.segmentClipId() == null || existing.contains(row.segmentClipId()) ? row : row.withoutClip())
            .toList();
    }

    private static String requiredId(Map<String, String> playerIds, String uuid) {
        String playerId = playerIds.get(uuid);
        if (playerId == null) {
            throw new IllegalStateException("findOrCreateIdsByMinecraftUuid returned no id for " + uuid);
        }
        return playerId;
    }

    record HeardSegment(String serverName, Instant startedAt, List<TranscriptLine> lines, @Nullable String clipId) {
        HeardSegment {
            lines = List.copyOf(lines);
        }
    }

    record DisruptiveMicrophone(String playerUuid, String username, String serverName, Instant startedAt, Instant endedAt) {
    }
}
