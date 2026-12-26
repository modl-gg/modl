package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.livemoderation.repository.JooqLiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.livemoderation.voice.VoiceLogs.DisruptiveMicrophone;
import gg.modl.backend.livemoderation.voice.VoiceLogs.HeardSegment;
import gg.modl.backend.log.repository.JooqVoiceLogRepository;
import gg.modl.backend.log.repository.VoiceLogKind;
import gg.modl.backend.log.repository.VoiceLogRow;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.LiveVoiceRecords;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class VoiceLogsContractTest {
    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void spokenLinesAndDisruptiveMicrophonesAreListedNewestFirst(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            JooqVoiceClipRepository clips = clips(database);
            VoiceLogs logs = new VoiceLogs(new JooqVoiceLogRepository(database.dsl(), database.unitOfWork()), players, clips,
                database.sequencer(), database.unitOfWork(), database.clock());
            database.unitOfWork().write(() -> clips.insert(clip("clip-1", MediaStatus.COMPLETE)));
            logs.disruptive(List.of(new DisruptiveMicrophone(SPEAKER, "Steve", "lobby", SqlTestDatabase.START,
                SqlTestDatabase.START.plusSeconds(60))));
            String playerId = players.findIdByMinecraftUuid(SPEAKER).orElseThrow();
            HeardSegment heard = new HeardSegment("lobby", SqlTestDatabase.START.plusSeconds(100),
                LiveVoiceFixtures.transcript("hello", "you banana").lines(), "clip-1");
            logs.spoken(new Speaker(playerId, SPEAKER, "Steve"), List.of(heard));

            List<VoiceLogRow> rows = logs.recentOf(SPEAKER.toUpperCase(Locale.ROOT));

            assertThat(rows).extracting(VoiceLogRow::kind)
                .containsExactly(VoiceLogKind.TRANSCRIPT, VoiceLogKind.TRANSCRIPT, VoiceLogKind.DISRUPTIVE);
            assertThat(rows.getFirst().text()).isEqualTo("you banana");
            assertThat(rows.getFirst().segmentClipId()).isEqualTo("clip-1");
            assertThat(rows.getLast().text()).isNull();
            assertThat(logs.recentOf("00000000-0000-4000-8000-0000000000ff")).isEmpty();
        }
    }

    @SqlContractTest
    void onlyAClipThatIsStoredCanBeListenedTo(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            JooqVoiceClipRepository clips = clips(database);
            JooqVoiceLogRepository repository = new JooqVoiceLogRepository(database.dsl(), database.unitOfWork());
            VoiceLogs logs = new VoiceLogs(repository, players, clips, database.sequencer(), database.unitOfWork(), database.clock());
            String playerId = database.unitOfWork().write(() -> {
                clips.insert(clip("stored", MediaStatus.COMPLETE));
                clips.insert(clip("uploading", MediaStatus.PENDING));
                return players.findOrCreateIdsByMinecraftUuid(Map.of(SPEAKER, "Steve"), SqlTestDatabase.START).get(SPEAKER);
            });
            logs.spoken(new Speaker(playerId, SPEAKER, "Steve"), List.of(heard("first", 100, "stored"), heard("second", 110, "uploading"),
                heard("third", 120, "deleted"), heard("fourth", 130, null)));

            assertThat(logs.recentOf(SPEAKER)).extracting(VoiceLogRow::text, VoiceLogRow::segmentClipId)
                .containsExactly(tuple("fourth", null), tuple("third", null), tuple("second", null), tuple("first", "stored"));
            assertThat(database.unitOfWork().read(() -> repository.findRecentByPlayer(playerId, 10)))
                .extracting(VoiceLogRow::segmentClipId).containsExactly(null, "deleted", "uploading", "stored");
        }
    }

    @SqlContractTest
    void theLiveVoiceRecordsOfAPlayerAreExportedAndPurged(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            JooqVoiceLogRepository repository = new JooqVoiceLogRepository(database.dsl(), database.unitOfWork());
            JooqLiveWatchRepository watches = new JooqLiveWatchRepository(database.dsl(), database.upserts());
            VoiceLogs logs = new VoiceLogs(repository, players, clips(database), database.sequencer(), database.unitOfWork(),
                database.clock());
            String other = "00000000-0000-4000-8000-000000000002";
            logs.disruptive(List.of(
                new DisruptiveMicrophone(SPEAKER, "Steve", "lobby", SqlTestDatabase.START, SqlTestDatabase.START.plusSeconds(60)),
                new DisruptiveMicrophone(other, "Alex", "lobby", SqlTestDatabase.START, SqlTestDatabase.START.plusSeconds(60))));
            String playerId = players.findIdByMinecraftUuid(SPEAKER).orElseThrow();
            database.unitOfWork().write(() -> watches.put(new LiveWatchRow(playerId, SPEAKER, "loud", "Owner", SqlTestDatabase.START,
                SqlTestDatabase.START.plusSeconds(3_600))));
            PlayerLiveVoiceRecords records = new PlayerLiveVoiceRecords(players, repository, watches, database.unitOfWork());

            LiveVoiceRecords.Exported exported = records.export(SPEAKER);
            assertThat(exported.voiceLogs()).singleElement().satisfies(entry -> assertThat(entry.kind()).isEqualTo("disruptive"));
            assertThat(exported.watched()).extracting(LiveVoiceRecords.WatchEntry::reason).containsExactly("loud");

            assertThat(records.purge(SPEAKER)).isEqualTo(new LiveVoiceRecords.Purged(1, 1));
            assertThat(records.export(SPEAKER)).isEqualTo(LiveVoiceRecords.Exported.NOTHING);
            assertThat(logs.recentOf(other)).hasSize(1);
        }
    }

    private static HeardSegment heard(String text, int startedAfterSeconds, @Nullable String clipId) {
        return new HeardSegment("lobby", SqlTestDatabase.START.plusSeconds(startedAfterSeconds), LiveVoiceFixtures.transcript(text).lines(),
            clipId);
    }

    private static JooqVoiceClipRepository clips(SqlTestDatabase database) {
        return new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
    }

    private static VoiceClip clip(String id, MediaStatus status) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(SPEAKER)
            .serverName("lobby")
            .storageKey("modl_instance/voice/" + id + ".modlvoice")
            .status(status)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(SqlTestDatabase.START)
            .build();
    }
}
