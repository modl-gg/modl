package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.repository.JooqAutomodEpisodeRepository;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.player.dto.request.CreatePunishmentRequest;
import gg.modl.backend.player.repository.JooqPlayerPunishmentLock;
import gg.modl.backend.player.service.PunishmentDurationCap;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.TicketEvidenceService.MediaRef;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class LiveOutcomeWriterContractTest {
    private static final String UUID_ALEX = UUID.randomUUID().toString();
    private static final EpisodeDraft.AutomatedMute MUTE = new EpisodeDraft.AutomatedMute(4, "low", 15, "abusive chat");

    @TempDir
    Path dataDirectory;

    private final TicketEvidenceService ticketEvidence = mock(TicketEvidenceService.class);
    private final PunishmentLifecycleService punishments = mock(PunishmentLifecycleService.class);
    private final LiveModerationNotices notices = mock(LiveModerationNotices.class);

    @SqlContractTest
    void episodesOfOnePlayerAndTargetShareOneOpenTicket(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            JooqAutomodEpisodeRepository episodes = episodes(harness);
            LiveOutcomeWriter writer = writer(harness, episodes);

            EpisodeWrite first = writer.record(draft("p1", "4", null), 50);
            EpisodeWrite second = writer.record(draft("p1", "4", null), 50);
            EpisodeWrite other = writer.record(draft("p1", "5", null), 50);

            assertThat(first.ticketCreated()).isTrue();
            assertThat(second.ticketCreated()).isFalse();
            assertThat(second.ticketId()).isEqualTo(first.ticketId());
            assertThat(other.ticketId()).isNotEqualTo(first.ticketId());
            assertThat(episodes.findByTicket(first.ticketId())).hasSize(2);
            assertThat(episodes.countTicketsOpenedSince(TicketHarness.NOW)).isEqualTo(2);
            assertThat(harness.stored(first.ticketId()).getSubject()).isEqualTo(LiveOutcomeWriter.SUBJECT_PREFIX + "Alex");
        }
    }

    @SqlContractTest
    void theDailyTicketLimitRefusesANewTicketButNotAnEpisodeOnAnOpenOne(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            LiveOutcomeWriter writer = writer(harness, episodes(harness));

            EpisodeWrite opened = writer.record(draft("p1", "4", null), 1);
            EpisodeWrite refused = writer.record(draft("p2", "4", null), 1);
            EpisodeWrite onOpen = writer.record(draft("p1", "4", null), 1);

            assertThat(opened.result()).isEqualTo(EpisodeWrite.Result.WRITTEN);
            assertThat(refused.result()).isEqualTo(EpisodeWrite.Result.TICKET_LIMIT);
            assertThat(onOpen.result()).isEqualTo(EpisodeWrite.Result.WRITTEN);
            verify(notices).ticketLimit(1);
        }
    }

    @SqlContractTest
    void anAutomatedMuteIsLinkedToItsEpisode(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            JooqAutomodEpisodeRepository episodes = episodes(harness);
            when(punishments.createAiPunishment(any(), any(), any(), any())).thenReturn("P-1");

            EpisodeWrite written = writer(harness, episodes).record(draft("p1", "4", MUTE), 50);

            assertThat(written.punishmentId()).isEqualTo("P-1");
            assertThat(episodes.findByTicket(written.ticketId())).extracting(AutomodEpisodeRow::punishmentId).containsExactly("P-1");
            ArgumentCaptor<CreatePunishmentRequest> request = ArgumentCaptor.forClass(CreatePunishmentRequest.class);
            verify(punishments, atLeastOnce()).createAiPunishment(any(), any(), request.capture(),
                eq(PunishmentDurationCap.atMost(Duration.ofMinutes(15))));
            assertThat(request.getValue().duration()).isNull();
        }
    }

    @SqlContractTest
    void aRefusedAutomatedMuteKeepsTheEpisodeForReview(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = episodes(harness);
            when(punishments.createAiPunishment(any(), any(), any(), any())).thenThrow(new ConflictException("refused", "REFUSED"));

            EpisodeWrite written = writer(harness, episodes).record(draft("p1", "4", MUTE), 50);

            assertThat(written.result()).isEqualTo(EpisodeWrite.Result.WRITTEN);
            assertThat(written.punishmentId()).isNull();
            assertThat(episodes.findByTicket(written.ticketId())).hasSize(1);
            verify(notices, never()).ticketLimit(1);
        }
    }

    @SqlContractTest
    void theFiftyFirstEpisodeOfATicketIsDroppedAndCounted(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = episodes(harness);
            LiveOutcomeWriter writer = writer(harness, episodes);
            String ticketId = null;
            for (int episode = 0; episode < LiveOutcomeWriter.MAX_EPISODES_PER_TICKET; episode++) {
                EpisodeWrite written = writer.record(draft("p1", "4", null), 50);
                assertThat(written.result()).isEqualTo(EpisodeWrite.Result.WRITTEN);
                ticketId = written.ticketId();
            }

            EpisodeWrite dropped = writer.record(draft("p1", "4", null), 50);

            assertThat(dropped.result()).isEqualTo(EpisodeWrite.Result.EPISODE_LIMIT);
            assertThat(episodes.findByTicket(ticketId)).hasSize(LiveOutcomeWriter.MAX_EPISODES_PER_TICKET);
            assertThat(episodes.findTicket(ticketId)).hasValueSatisfying(ticket -> {
                assertThat(ticket.episodeCount()).isEqualTo(LiveOutcomeWriter.MAX_EPISODES_PER_TICKET);
                assertThat(ticket.droppedEpisodes()).isEqualTo(1);
            });
        }
    }

    @SqlContractTest
    void aSpokenEpisodeOpensAPlayerTicketQuotesByReferenceAndAttachesEachClipOnce(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = episodes(harness);
            Instant spokenAt = harness.database().clock().instant();
            List<EpisodeEvidence> evidence = List.of(
                EpisodeEvidence.voice(new EpisodeEvidence.SpokenQuote("clip-1", UUID_ALEX, "line-1"), spokenAt, "lobby", true),
                EpisodeEvidence.voice(new EpisodeEvidence.SpokenQuote("clip-1", UUID_ALEX, "line-2"), spokenAt, "lobby", true));

            EpisodeWrite written = writer(harness, episodes).record(new EpisodeDraft("p1", UUID_ALEX, "Alex", "4", EpisodeSource.VOICE,
                evidence, null, "fingerprint", null), 50);

            String ticketId = written.ticketId();
            assertThat(ticketId).startsWith(TicketCategory.PLAYER.getTicketPrefix());
            assertThat(episodes.findByTicket(ticketId)).singleElement().satisfies(episode -> {
                assertThat(episode.source()).isEqualTo(EpisodeSource.VOICE);
                assertThat(episode.evidence()).containsExactlyElementsOf(evidence);
                assertThat(episode.evidence()).allSatisfy(line -> assertThat(line.text()).isEmpty());
            });
            verify(ticketEvidence, times(1)).linkRequestedCapture(ticketId, new MediaRef(MediaKind.VOICE, "clip-1"));
        }
    }

    private static JooqAutomodEpisodeRepository episodes(TicketHarness harness) {
        return new JooqAutomodEpisodeRepository(harness.database().dsl());
    }

    private LiveOutcomeWriter writer(TicketHarness harness, JooqAutomodEpisodeRepository episodes) {
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(TestServers.server("server", "owner@example.com"));
        return new LiveOutcomeWriter(episodes, harness.inserter(), ticketEvidence, punishments,
            new JooqPlayerPunishmentLock(harness.database().childRows()), mock(TicketPanelInvalidation.class), instance, mock(AutomodDigest.class), notices, harness.database().unitOfWork(),
            harness.database().clock());
    }

    private static EpisodeDraft draft(String playerId, String target, EpisodeDraft.@Nullable AutomatedMute act) {
        return new EpisodeDraft(playerId, UUID_ALEX, "Alex", target, EpisodeSource.CHAT, List.of(), null, "fingerprint", act);
    }
}
