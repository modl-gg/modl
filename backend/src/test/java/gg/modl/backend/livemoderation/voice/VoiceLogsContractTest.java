package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.repository.JooqLiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.livemoderation.voice.VoiceLogs.DisruptiveMicrophone;
import gg.modl.backend.livemoderation.voice.VoiceLogs.HeardSegment;
import gg.modl.backend.log.repository.JooqVoiceLogRepository;
import gg.modl.backend.log.repository.VoiceLogKind;
import gg.modl.backend.log.repository.VoiceLogRow;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.service.LiveVoiceRecords;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.io.TempDir;

class VoiceLogsContractTest {
    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void spokenLinesAndDisruptiveMicrophonesAreListedNewestFirst(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            VoiceLogs logs = new VoiceLogs(new JooqVoiceLogRepository(database.dsl(), database.unitOfWork()), players, database.sequencer(),
                database.unitOfWork(), database.clock());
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
    void theLiveVoiceRecordsOfAPlayerAreExportedAndPurged(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            JooqVoiceLogRepository repository = new JooqVoiceLogRepository(database.dsl(), database.unitOfWork());
            JooqLiveWatchRepository watches = new JooqLiveWatchRepository(database.dsl(), database.upserts());
            VoiceLogs logs = new VoiceLogs(repository, players, database.sequencer(), database.unitOfWork(), database.clock());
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
}
