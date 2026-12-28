package gg.modl.backend.ai.service;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.ai.analysis.AnalysisRound;
import gg.modl.backend.ai.analysis.EvidenceLine;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportAnalysisAttempts;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.ReportEvidenceAssembler;
import gg.modl.backend.ai.analysis.ReportVoiceLoader;
import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.capability.UsageLedgerDocument;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.AnalysisQuote;
import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.decision.PunishedOffences;
import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.ai.usage.AiReporterLimiter;
import gg.modl.backend.ai.usage.AiRuntimeState;
import gg.modl.backend.ai.usage.AiUsageGuard;
import gg.modl.backend.ai.usage.ReportAnalysisPriority;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.repository.PlayerPunishmentLock;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentDurationCap;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.player.service.PunishmentModificationAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.JooqTicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.backend.transcription.job.JooqTranscriptionJobRepository;
import gg.modl.backend.transcription.job.TranscriptionJobRepository;
import gg.modl.backend.transcription.job.TranscriptionJobStatus;
import gg.modl.backend.transcription.job.TranscriptionJobs;
import gg.modl.backend.transcription.job.TranscriptionRequester;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.transcription.transcript.JooqVoiceTranscriptRepository;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipSnapshots;
import gg.modl.backend.voice.service.VoicePlayerNames;
import gg.modl.proto.modl.v1.PanelResource;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.stubbing.Answer;
import org.slf4j.LoggerFactory;

class AITicketAnalysisServiceTest {
    private static final String REPORT = "CHAT-100001";
    private static final String STAFF_CLOSE_REPLY = "staff-close";
    private static final String ACTOR = "mod@example.com";
    private static final String REPORTED = "22222222-3333-4444-5555-666666666666";
    private static final int WAIT_SECONDS = 30;
    private static final int MANUAL_BAN = 2;
    private static final int CHAT_ABUSE = 6;
    private static final int TARGETING = 8;
    private static final Duration PAUSE_OVER = Duration.ofMinutes(16);
    private static final String PUNISHMENT_ID = "P-AI-1";
    private static final String VOICE_REPORT = "PLAYER-100002";
    private static final String REPORTER = "33333333-4444-4555-8666-777777777777";
    private static final String CLIP = "clip-1";
    private static final String OTHER_CLIP = "clip-2";
    private static final String CLIP_JOB = "clip-1-job";
    private static final String SUBJECT_LINE = "you are all trash";

    private final Server server = TestServers.server("server", "admin@example.com");
    private static final AiConnection CONNECTION = new AiConnection(new AiProviderCatalog().find("openai").orElseThrow(),
        URI.create("https://api.openai.com/v1"), "key", "model", null);

    private final AiConnections connections = mock(AiConnections.class);
    private final AiCompleter completer = mock(AiCompleter.class);
    private final UsageLedger ledger = mock(UsageLedger.class);
    private final AIModerationSettingsService settingsService = mock(AIModerationSettingsService.class);
    private final PunishmentLifecycleService lifecycle = mock(PunishmentLifecycleService.class);
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PlayerPunishmentLock playerLock = mock(PlayerPunishmentLock.class);
    private final TicketChangeAuthorizer changeAuthorizer = mock(TicketChangeAuthorizer.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentModificationAuthorizer modificationAuthorizer = mock(PunishmentModificationAuthorizer.class);
    private final AiDecisions decisions = mock(AiDecisions.class);
    private final ReportAnalysisAttempts attempts = new ReportAnalysisAttempts();
    private final Set<String> automodTicketIds = new HashSet<>();

    @TempDir
    Path dataDirectory;

    @BeforeEach
    void defaultPunishmentTypes() {
        when(connections.state()).thenReturn(readyState());
        when(ledger.read()).thenReturn(UsageLedgerDocument.EMPTY);
        when(lifecycle.createAutomatedPunishment(any(), any(), any(), any())).thenReturn(PUNISHMENT_ID);
        when(lifecycle.createSuggestedPunishment(any(), any(), any(), any())).thenReturn(PUNISHMENT_ID);
        when(types.getPunishmentTypeByOrdinal(eq(server), anyInt())).thenAnswer(invocation -> DefaultPunishmentTypes.getAll().stream()
            .filter(type -> type.getOrdinal() == (int) invocation.getArgument(1))
            .findFirst());
    }

    @SqlContractTest
    void aSuggestedCoreTypeIsNeverActedOnBecauseItHasNoConfiguredLength(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerWith(response("0.95", MANUAL_BAN));

            service(harness).analyzeTicketAsync(server, REPORT);

            assertNeverActedOn(harness);
        }
    }

    @SqlContractTest
    void theWriterRefusesToAutomateACoreTypeEvenWhenTheModelNamesIt(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();

            AIAnalysisResult confident = suggestion(MANUAL_BAN).toBuilder().confidence(0.99).build();

            writer(harness).record(server, REPORT, verdict(confident));

            assertOnlySuggested(harness);
        }
    }

    @SqlContractTest
    void theModelIsOfferedOnlyTheTypesThatCanTakeItsSuggestion(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.10");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(completer).complete(any(), argThat(request -> request.system().contains("(Chat Abuse)")
                && !request.system().contains("(Manual Ban)")), any(), any());
        }
    }

    @SqlContractTest
    void anAutomodTicketIsNeverAnalysedAgainAsAReport(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerWith(response("0.99", CHAT_ABUSE));
            automodTicketIds.add(REPORT);

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(completer, never()).complete(any(), any(), any(), any());
            assertNeverActedOn(harness);
        }
    }

    @SqlContractTest
    void applyingASuggestedCoreTypeIsRefused(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion(MANUAL_BAN))) {
            enable();

            assertRefused(AITicketAnalysisService.SUGGESTION_TYPE_INELIGIBLE,
                () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void applyingATypeTheAiWasNotConfiguredForIsRefused(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion(TARGETING))) {
            enable();

            assertRefused(AITicketAnalysisService.SUGGESTION_TYPE_INELIGIBLE,
                () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void applyingNeedsTheTicketClosePermissionBeforeTheTicketIsRead(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            enable();
            doThrow(new ForbiddenException("denied"))
                .when(changeAuthorizer).requirePermitted(server, ACTOR, EnumSet.of(TicketChange.STATUS));

            assertThrows(ForbiddenException.class, () -> service(harness).applyAISuggestion(server, "CHAT-999999", ACTOR));
            assertThrows(ForbiddenException.class, () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));

            Ticket stored = harness.stored(REPORT);
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertFalse(stored.isLocked());
            assertNull(stored.getAiAnalysis().getAppliedBy());
            assertEquals(List.of(), stored.getNotes());
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void dismissingNeedsTheTicketReplyPermission(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            doThrow(new ForbiddenException("denied"))
                .when(changeAuthorizer).requirePermitted(server, ACTOR, EnumSet.of(TicketChange.DETAILS));

            assertThrows(ForbiddenException.class, () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            assertFalse(harness.stored(REPORT).getAiAnalysis().isDismissed());
        }
    }

    @SqlContractTest
    void aMissingTicketIsNotFound(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            assertRefused(AITicketAnalysisService.TICKET_NOT_FOUND,
                () -> service(harness).applyAISuggestion(server, "CHAT-999999", ACTOR));
            assertRefused(AITicketAnalysisService.TICKET_NOT_FOUND,
                () -> service(harness).dismissAISuggestion(server, "CHAT-999999", ACTOR));
        }
    }

    @SqlContractTest
    void aConfidentViolationIsActedOnOnce(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            when(players.findByMinecraftUuid(REPORTED)).thenReturn(Optional.of(Player.builder().id("player-1").build()));
            answer("0.95");

            service(harness).analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertTrue(stored.isLocked());
            assertTrue(stored.getAiAnalysis().isWasAppliedAutomatically());
            assertEquals("AI Moderator", stored.getAiAnalysis().getAppliedBy());
            assertEquals(1, stored.getReplies().size());
            assertEquals(1, stored.getNotes().size());
            verify(playerLock).lock("player-1");
            verify(lifecycle, times(1)).createAutomatedPunishment(eq(server), eq(UUID.fromString(REPORTED)), any(),
                eq(PunishmentDurationCap.NONE));
        }
    }

    @SqlContractTest
    void anAutomatedActionTellsTheReporterOnceThatTheReportClosed(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.95");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(harness.notifications(), times(1))
                .notifyTicketClosed(eq(server), argThat(ticket -> REPORT.equals(ticket.getId()) && ticket.isLocked()));
        }
    }

    @SqlContractTest
    void anAppliedSuggestionTellsTheReporterOnceThatTheReportClosed(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            when(harness.staff().findByEmail(ACTOR))
                .thenReturn(Optional.of(Staff.builder().id("staff-7").username("Mod").email(ACTOR).build()));
            enable();

            service(harness).applyAISuggestion(server, REPORT, ACTOR);

            verify(harness.notifications(), times(1))
                .notifyTicketClosed(eq(server), argThat(ticket -> REPORT.equals(ticket.getId()) && ticket.isLocked()));
        }
    }

    @SqlContractTest
    void aSuggestionThatIsOnlyRecordedSendsNoClosedNotification(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.5");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(harness.notifications(), never()).notifyTicketClosed(any(), any());
        }
    }

    @SqlContractTest
    void aTicketWithoutAnAnalysisHasNoSuggestionToApplyOrDismiss(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();

            assertRefused(AITicketAnalysisService.SUGGESTION_MISSING,
                () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));
            assertRefused(AITicketAnalysisService.SUGGESTION_MISSING,
                () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            assertEquals(0, harness.stored(REPORT).getVersion());
        }
    }

    @SqlContractTest
    void aProbeThatEndsBeforeTheModelCallLetsTheNextReportProbe(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            AIModerationSettings reviewOff = AIModerationSettings.builder().enableAIReview(false).build();
            when(settingsService.getAIModerationSettings(server)).thenReturn(settings(false, true), reviewOff, settings(false, true));
            answerWith(response("0.1"));
            harness.insert(TicketHarness.ticket("CHAT-100002").type(TicketCategory.CHAT).reportedPlayerUuid(REPORTED)
                .chatMessages(List.of(new Ticket.ChatMessage("more", NOW, "Player"))));
            AITicketAnalysisService service = service(harness, halfOpenRuntime());

            service.analyzeTicketAsync(server, REPORT);
            service.analyzeTicketAsync(server, "CHAT-100002");

            verify(completer, times(1)).complete(any(), any(), any(), any());
            assertNotNull(harness.stored("CHAT-100002").getAiAnalysis());
        }
    }

    @SqlContractTest
    void thePromptKeepsChatOutOfTheSystemInstruction(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.1");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(completer).complete(any(), argThat(request -> !request.system().contains("bad chat")
                && request.user().contains("BEGIN_UNTRUSTED_EVIDENCE")
                && request.user().contains("END_UNTRUSTED_EVIDENCE") && request.user().contains("bad chat")), any(), any());
        }
    }

    @SqlContractTest
    void confidenceOutsideTheUnitIntervalIsLeftForHumanReview(DialectTarget target) {
        for (String confidence : List.of("85", "5", "1.0001", "-1", "\"NaN\"", "\"Infinity\"", "\"-Infinity\"", "\"0.9\"")) {
            try (TicketHarness harness = chatReport(target, null)) {
                answer(confidence);

                service(harness).analyzeTicketAsync(server, REPORT);

                assertNeverActedOn(harness);
                assertNull(harness.stored(REPORT).getAiAnalysis());
            }
        }
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.84");

            service(harness).analyzeTicketAsync(server, REPORT);

            assertOnlySuggested(harness);
        }
    }

    @SqlContractTest
    void theBoundsOfTheActingRangeQualify(DialectTarget target) {
        for (String confidence : List.of("0.85", "1.0")) {
            try (TicketHarness harness = chatReport(target, null)) {
                answer(confidence);

                service(harness).analyzeTicketAsync(server, REPORT);

                assertTrue(harness.stored(REPORT).getAiAnalysis().isWasAppliedAutomatically());
            }
        }
        verify(lifecycle, times(2)).createAutomatedPunishment(any(), any(), any(), any());
    }

    @SqlContractTest
    void aPreviouslyAppliedOrDismissedAnalysisIsNeverActedOnAgain(DialectTarget target) {
        List<AIAnalysisResult> handled = List.of(
            suggestion().toBuilder().wasAppliedAutomatically(true).build(),
            suggestion().asDismissed(),
            suggestion().withAppliedBy("Mod"));
        for (AIAnalysisResult previous : handled) {
            try (TicketHarness harness = chatReport(target, previous)) {
                answer("0.99");

                service(harness).analyzeTicketAsync(server, REPORT);

                assertEquals(previous, harness.stored(REPORT).getAiAnalysis());
                assertEquals(TicketStatus.OPEN, harness.stored(REPORT).getStatus());
            }
        }
        verifyNoPunishment();
        verify(completer, never()).complete(any(), any(), any(), any());
    }

    @SqlContractTest
    void aTicketClosedDuringTheModelCallIsNotActedOn(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerAfter(() -> staffClosesTheReport(harness), response("0.99"));

            service(harness).analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertFalse(stored.getAiAnalysis().isWasAppliedAutomatically());
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertEquals(List.of(STAFF_CLOSE_REPLY), stored.getReplies().stream().map(TicketReply::getId).toList());
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void aDismissalDuringTheModelCallSurvives(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerAfter(() -> {
                AIAnalysisResult dismissed = suggestion().asDismissed();
                harness.tickets().updateHeader(REPORT, harness.stored(REPORT).getVersion(),
                    TicketHeaderPatch.builder().updatedAt(NOW).aiAnalysis(dismissed).build());
            }, response("0.99"));

            service(harness).analyzeTicketAsync(server, REPORT);

            assertTrue(harness.stored(REPORT).getAiAnalysis().isDismissed());
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void automationSwitchedOffDuringTheModelCallIsNotActedOn(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            when(settingsService.getAIModerationSettings(server)).thenReturn(settings(true, true), settings(false, true));
            answerWith(response("0.99"));

            service(harness).analyzeTicketAsync(server, REPORT);

            assertOnlySuggested(harness);
        }
    }

    @SqlContractTest
    void aTypeDisabledDuringTheModelCallIsNotActedOn(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            when(settingsService.getAIModerationSettings(server))
                .thenReturn(settings(true, true), settings(true, true), settings(true, false));
            answerWith(response("0.99"));

            service(harness).analyzeTicketAsync(server, REPORT);

            assertOnlySuggested(harness);
        }
    }

    @SqlContractTest
    void theModelCallNeverOverwritesAReplyWrittenMeanwhile(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerAfter(() -> harness.tickets().appendReply(REPORT, TicketHarness.reply("meanwhile").build(), NOW), response("0.2"));

            service(harness).analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertEquals(1, stored.getReplies().size());
            assertNotNull(stored.getAiAnalysis());
        }
    }

    @SqlContractTest
    void twoConcurrentAnalysesPunishOnce(DialectTarget target) throws Exception {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            CyclicBarrier bothAnswered = new CyclicBarrier(2);
            when(completer.complete(any(), any(), any(), any())).thenAnswer(invocation -> {
                bothAnswered.await(WAIT_SECONDS, TimeUnit.SECONDS);
                return completed(response("0.99"));
            });
            AITicketAnalysisService one = service(harness);
            AITicketAnalysisService other = service(harness);

            ExecutorService threads = Executors.newFixedThreadPool(2);
            try {
                Future<?> first = threads.submit(() -> one.analyzeTicketAsync(server, REPORT));
                Future<?> second = threads.submit(() -> other.analyzeTicketAsync(server, REPORT));
                first.get(WAIT_SECONDS, TimeUnit.SECONDS);
                second.get(WAIT_SECONDS, TimeUnit.SECONDS);
            } finally {
                threads.shutdownNow();
            }

            verify(lifecycle, times(1)).createAutomatedPunishment(any(), any(), any(), any());
            Ticket stored = harness.stored(REPORT);
            assertEquals(1, stored.getReplies().size());
            assertTrue(stored.getAiAnalysis().isWasAppliedAutomatically());
        }
    }

    @SqlContractTest
    void aRequestWhileTheTicketIsBeingAnalysedRunsOnceAfterwardsWithoutAskingAgain(DialectTarget target) throws Exception {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            CountDownLatch asked = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            when(completer.complete(any(), any(), any(), any())).thenAnswer(invocation -> {
                asked.countDown();
                release.await(WAIT_SECONDS, TimeUnit.SECONDS);
                return completed(response("0.99"));
            });
            AITicketAnalysisService service = service(harness);

            ExecutorService threads = Executors.newFixedThreadPool(1);
            try {
                Future<?> running = threads.submit(() -> service.analyzeTicketAsync(server, REPORT));
                assertTrue(asked.await(WAIT_SECONDS, TimeUnit.SECONDS));
                service.analyzeTicketAsync(server, REPORT);
                release.countDown();
                running.get(WAIT_SECONDS, TimeUnit.SECONDS);
            } finally {
                threads.shutdownNow();
            }

            verify(completer, times(1)).complete(any(), any(), any(), any());
            verify(lifecycle, times(1)).createAutomatedPunishment(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aFailedPunishmentRollsBackAndKeepsTheSuggestion(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.99");
            when(lifecycle.createAutomatedPunishment(any(), any(), any(), any())).thenThrow(new IllegalStateException("no player"));

            service(harness).analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertFalse(stored.getAiAnalysis().isWasAppliedAutomatically());
            assertEquals(List.of(), stored.getReplies());
        }
    }

    @SqlContractTest
    void aFailedPassKeepsTheRequestedRerun(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            AITicketAnalysisService service = service(harness);
            when(completer.complete(any(), any(), any(), any())).thenAnswer(invocation -> {
                service.analyzeTicketAsync(server, REPORT);
                throw new IllegalStateException("the first pass broke");
            }).thenReturn(completed(response("0.5")));

            service.analyzeTicketAsync(server, REPORT);

            assertNotNull(harness.stored(REPORT).getAiAnalysis());
            verify(completer, times(2)).complete(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aPassThatEndsWithAnErrorLeavesTheTicketFree(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            AITicketAnalysisService service = service(harness);
            when(completer.complete(any(), any(), any(), any())).thenThrow(new AssertionError("broken"))
                .thenReturn(completed(response("0.5")));

            assertThrows(AssertionError.class, () -> service.analyzeTicketAsync(server, REPORT));
            service.analyzeTicketAsync(server, REPORT);

            assertNotNull(harness.stored(REPORT).getAiAnalysis());
        }
    }

    @SqlContractTest
    void aRetryNeverAsksARunningAnalysisToRunAgain(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            AITicketAnalysisService service = service(harness);
            when(completer.complete(any(), any(), any(), any())).thenAnswer(invocation -> {
                service.retryAsync(server, REPORT);
                return completed("not json at all");
            });

            service.retryAsync(server, REPORT);

            verify(completer, times(1)).complete(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void onlyAFailureUsesUpTheAttemptsOfAReport(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            for (AiFailureKind deferred : List.of(AiFailureKind.HOURLY_BUDGET, AiFailureKind.DAILY_BUDGET, AiFailureKind.BUSY)) {
                failWith(deferred);
                service(harness).retryAsync(server, REPORT);
            }
            assertTrue(attempts.mayTry(REPORT));

            AiRuntimeState paused = runtime();
            paused.recordFailure(AiFailureKind.AUTH);
            service(harness, paused).retryAsync(server, REPORT);
            assertTrue(attempts.mayTry(REPORT));

            failWith(AiFailureKind.TIMEOUT);
            service(harness).retryAsync(server, REPORT);
            service(harness).retryAsync(server, REPORT);
            assertTrue(attempts.mayTry(REPORT));
            service(harness).retryAsync(server, REPORT);
            assertFalse(attempts.mayTry(REPORT));
        }
    }

    @SqlContractTest
    void aRefusedReportIsNotTriedAgain(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            failWith(AiFailureKind.REFUSED);

            service(harness).analyzeTicketAsync(server, REPORT);

            assertFalse(attempts.mayTry(REPORT));
        }
    }

    @SqlContractTest
    void aReportStaysOpenForALaterTryWhileReviewIsOff(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            when(settingsService.getAIModerationSettings(server)).thenReturn(AIModerationSettings.builder().enableAIReview(false).build());
            AITicketAnalysisService service = service(harness);

            service.analyzeTicketAsync(server, REPORT);

            assertTrue(attempts.mayTry(REPORT));
            assertFalse(service.acceptsWork(server));
            enable();
            assertTrue(service.acceptsWork(server));
        }
    }

    @SqlContractTest
    void noWorkIsAcceptedWhileTheLaneIsPaused(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            AiRuntimeState paused = runtime();
            paused.recordFailure(AiFailureKind.AUTH);

            assertFalse(service(harness, paused).acceptsWork(server));
        }
    }

    @SqlContractTest
    void aRefusedAutomatedActionIsLoggedWithItsReason(DialectTarget target) {
        Logger logger = (Logger) LoggerFactory.getLogger(AiAnalysisWriter.class);
        ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.99");
            when(lifecycle.createAutomatedPunishment(any(), any(), any(), any()))
                .thenThrow(new ConflictException("The player is already serving a punishment of this kind",
                    PunishmentLifecycleService.ALREADY_IN_FORCE));

            service(harness).analyzeTicketAsync(server, REPORT);

            assertOnlyRecorded(harness);
            assertTrue(logged.list.stream().map(ILoggingEvent::getFormattedMessage)
                .anyMatch(line -> line.contains(REPORT) && line.contains(PunishmentLifecycleService.ALREADY_IN_FORCE)));
            assertTrue(logged.list.stream().map(ILoggingEvent::getFormattedMessage).noneMatch(line -> line.contains("bad chat")));
        } finally {
            logger.detachAppender(logged);
        }
    }

    @SqlContractTest
    void aStoredSuggestionRefreshesOpenPanelsOnce(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.5");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, REPORT);
        }
    }

    @SqlContractTest
    void theSameLinesInTwoReportsPunishOnce(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            harness.insert(TicketHarness.ticket("CHAT-100002").type(TicketCategory.CHAT).reportedPlayer("Player")
                .reportedPlayerUuid(REPORTED).chatMessages(List.of(new Ticket.ChatMessage("bad chat", NOW, "Player"))));
            punishedPlayer();
            answer("0.95");
            AITicketAnalysisService service = service(harness);

            service.analyzeTicketAsync(server, REPORT);
            service.analyzeTicketAsync(server, "CHAT-100002");

            verify(lifecycle, times(1)).createAutomatedPunishment(any(), any(), any(), any());
            Ticket second = harness.stored("CHAT-100002");
            assertEquals(TicketStatus.OPEN, second.getStatus());
            assertTrue(second.getAiAnalysis().hasViolation());
            assertFalse(second.getAiAnalysis().isHandled());

            service.applyAISuggestion(server, "CHAT-100002", ACTOR);

            verify(lifecycle, times(1)).createSuggestedPunishment(any(), any(), eq(ACTOR), any());
        }
    }

    @SqlContractTest
    void linesWithoutATimeCountFromTheReport(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            harness.insert(TicketHarness.ticket(REPORT).type(TicketCategory.CHAT).reportedPlayer("Player").reportedPlayerUuid(REPORTED)
                .created(NOW.plus(Duration.ofMinutes(10))).chatMessages(List.of(new Ticket.ChatMessage("bad chat", null, "Player"))));
            when(players.findByMinecraftUuid(REPORTED)).thenReturn(Optional.of(Player.builder().id("player-1").build()));
            when(punishments.findByPlayer("player-1")).thenReturn(List.of(automatedPunishment(false).punishment()));
            answer("0.95");

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(lifecycle, times(1)).createAutomatedPunishment(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void anActionWithoutASeverityIsNotASuggestion(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerWith("{\"analysis\":\"x\",\"confidence\":0.99,\"punishmentTypeId\":\"6\"}");

            service(harness).analyzeTicketAsync(server, REPORT);

            assertNull(harness.stored(REPORT).getAiAnalysis());
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void anUnparsableAnswerStoresNothing(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerWith("not json at all");

            service(harness).analyzeTicketAsync(server, REPORT);

            assertEquals(0, harness.stored(REPORT).getVersion());
        }
    }

    @SqlContractTest
    void applyingRecordsTheStaffMemberByNameAndIdAndOnlyWorksOnce(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            when(harness.staff().findByEmail(ACTOR))
                .thenReturn(Optional.of(Staff.builder().id("staff-7").username("ServerDerivedStaff").email(ACTOR).build()));
            when(types.getPunishmentTypeName(eq(server), anyInt())).thenReturn("Chat Abuse");
            enable();
            AITicketAnalysisService service = service(harness);

            service.applyAISuggestion(server, REPORT, ACTOR);
            assertRefused(AITicketAnalysisService.SUGGESTION_HANDLED, () -> service.applyAISuggestion(server, REPORT, ACTOR));

            Ticket stored = harness.stored(REPORT);
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertEquals("ServerDerivedStaff", stored.getAiAnalysis().getAppliedBy());
            assertFalse(stored.getAiAnalysis().isWasAppliedAutomatically());
            assertEquals("ServerDerivedStaff", stored.getNotes().getFirst().getIssuerName());
            verify(lifecycle, times(1)).createSuggestedPunishment(any(), any(), eq(ACTOR),
                argThat(request -> "staff-7".equals(request.issuerId()) && "ServerDerivedStaff".equals(request.issuerName())));
        }
    }

    @SqlContractTest
    void aSuggestionForAPlayerWhoseUuidIsStoredWithoutDashesIsApplied(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            harness.insert(TicketHarness.ticket(REPORT).type(TicketCategory.CHAT).reportedPlayer("Player")
                .reportedPlayerUuid(REPORTED.replace("-", "")).aiAnalysis(suggestion()));
            when(harness.staff().findByEmail(ACTOR))
                .thenReturn(Optional.of(Staff.builder().id("staff-7").username("ServerDerivedStaff").email(ACTOR).build()));
            when(types.getPunishmentTypeName(eq(server), anyInt())).thenReturn("Chat Abuse");
            enable();

            service(harness).applyAISuggestion(server, REPORT, ACTOR);

            verify(lifecycle, times(1)).createSuggestedPunishment(any(), eq(UUID.fromString(REPORTED)), eq(ACTOR), any());
        }
    }

    @SqlContractTest
    void applyingOnAClosedTicketIsRefused(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            staffClosesTheReport(harness);

            assertRefused(AITicketAnalysisService.TICKET_CLOSED, () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void applyingWithoutAValidPlayerUuidIsRefused(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            harness.insert(TicketHarness.ticket(REPORT).reportedPlayerUuid("not-a-uuid").aiAnalysis(suggestion()));

            assertRefused(AITicketAnalysisService.SUGGESTION_PLAYER_INVALID,
                () -> service(harness).applyAISuggestion(server, REPORT, ACTOR));
        }
    }

    @SqlContractTest
    void dismissingMarksTheAnalysis(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            service(harness).dismissAISuggestion(server, REPORT, ACTOR);

            assertTrue(harness.stored(REPORT).getAiAnalysis().isDismissed());
            verify(changeAuthorizer).requirePermitted(server, ACTOR, EnumSet.of(TicketChange.DETAILS));
        }
    }

    @SqlContractTest
    void anAnalysisThatWasAlreadyAppliedCannotBeDismissed(DialectTarget target) {
        AIAnalysisResult applied = suggestion().appliedAutomaticallyBy(AiAnalysisWriter.AI_MODERATOR);
        try (TicketHarness harness = chatReport(target, applied)) {
            assertRefused(AITicketAnalysisService.SUGGESTION_HANDLED,
                () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            assertFalse(harness.stored(REPORT).getAiAnalysis().isDismissed());
        }
    }

    @SqlContractTest
    void nothingIsSentWhenTheConnectionIsNotReady(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            when(connections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.MODEL_MISSING, CONNECTION.provider(),
                Optional.of(CONNECTION), CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(completer, never()).complete(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void nothingIsSentWhenReviewIsOffOrNoTypeCanTakeASuggestion(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            when(settingsService.getAIModerationSettings(server)).thenReturn(AIModerationSettings.builder().enableAIReview(false)
                .aiPunishmentConfigs(Map.of(String.valueOf(CHAT_ABUSE), config(CHAT_ABUSE, "Chat Abuse", true))).build());
            service(harness).analyzeTicketAsync(server, REPORT);

            when(settingsService.getAIModerationSettings(server)).thenReturn(AIModerationSettings.builder().enableAIReview(true)
                .aiPunishmentConfigs(Map.of(String.valueOf(MANUAL_BAN), config(MANUAL_BAN, "Manual Ban", true))).build());
            service(harness).analyzeTicketAsync(server, REPORT);

            verify(completer, never()).complete(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aFailedOutcomeIsRecordedAndNeverParsed(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            when(completer.complete(any(), any(), any(), any()))
                .thenReturn(new AiOutcome.Failed(AiCallFailure.of(AiFailureKind.TRUNCATED), CONNECTION.provider().initialShape()));
            AiRuntimeState runtime = runtime();

            service(harness, runtime).analyzeTicketAsync(server, REPORT);

            assertEquals(0, harness.stored(REPORT).getVersion());
            assertEquals(AiFailureKind.TRUNCATED, runtime.view().lastFailure());
        }
    }

    @SqlContractTest
    void aReporterOverTheLimitIsSkippedBeforeAnySend(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answer("0.1");
            when(connections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.READY, CONNECTION.provider(),
                Optional.of(CONNECTION), CapabilityEnvironment.Managed.NONE, new AiUsageLimits(60, 500, 1, 2, 4096)));
            AiRuntimeState runtime = runtime();
            AITicketAnalysisService service = service(harness, runtime);

            service.analyzeTicketAsync(server, REPORT);
            harness.insert(TicketHarness.ticket("CHAT-100002").type(TicketCategory.CHAT).reportedPlayerUuid(REPORTED)
                .chatMessages(List.of(new Ticket.ChatMessage("more", NOW, "Player"))));
            service.analyzeTicketAsync(server, "CHAT-100002");

            verify(completer, times(1)).complete(any(), any(), any(), any());
            assertEquals(AiFailureKind.REPORTER_LIMIT, runtime.view().lastFailure());
        }
    }

    @SqlContractTest
    void aNewlyNegotiatedShapeIsRecordedForTheConnection(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            AiRequestShape lowered = CONNECTION.provider().initialShape().withOutputMode(AiRequestShape.OutputMode.JSON_OBJECT);
            when(completer.complete(any(), any(), any(), any())).thenReturn(new AiOutcome.Completed(response("0.1"), lowered, null));

            service(harness).analyzeTicketAsync(server, REPORT);

            verify(connections).recordShape(CONNECTION.withShape(CONNECTION.provider().initialShape()), lowered, null);
        }
    }

    @SqlContractTest
    void anAutomatedActionSurvivesAnInjectedRetry(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()), new RetryInjection())) {
            harness.insert(TicketHarness.ticket(REPORT).type(TicketCategory.CHAT).reportedPlayer("Player").reportedPlayerUuid(REPORTED)
                .chatMessages(List.of(new Ticket.ChatMessage("bad chat", NOW, "Player"))));
            answer("0.95");

            service(harness).analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertTrue(stored.getAiAnalysis().isWasAppliedAutomatically());
            assertEquals(1, stored.getReplies().size());
            assertEquals(1, stored.getNotes().size());
        }
    }

    @SqlContractTest
    void theTicketIsAlreadyClosedWhenThePunishmentClosesItsLinkedTickets(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.95");
            when(lifecycle.createAutomatedPunishment(any(), any(), any(), any())).thenAnswer(invocation -> {
                staffClosesTheReport(harness);
                return "punishment-1";
            });

            service(harness).analyzeTicketAsync(server, REPORT);

            assertEquals(1, harness.stored(REPORT).getReplies().size());
            assertFalse(harness.stored(REPORT).getReplies().stream().anyMatch(reply -> STAFF_CLOSE_REPLY.equals(reply.getId())));
        }
    }

    @SqlContractTest
    void aViolationWhoseQuoteIsNotInTheEvidenceIsUnverifiedAndNeverActedOn(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            enable();
            answerWith(response("0.99", CHAT_ABUSE, "words nobody wrote"));

            service(harness).analyzeTicketAsync(server, REPORT);

            AIAnalysisResult stored = harness.stored(REPORT).getAiAnalysis();
            assertTrue(stored.isUnverified());
            assertTrue(stored.hasViolation());
            assertNeverActedOn(harness);
        }
    }

    @SqlContractTest
    void aVerifiedViolationKeepsItsQuoteAndThePunishmentItApplied(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, null)) {
            answer("0.95");

            service(harness).analyzeTicketAsync(server, REPORT);

            AIAnalysisResult stored = harness.stored(REPORT).getAiAnalysis();
            assertFalse(stored.isUnverified());
            assertEquals(List.of(new AnalysisQuote.ChatQuote(0, "bad chat")), stored.getQuotes());
            assertEquals(PUNISHMENT_ID, stored.getPunishmentId());
            verify(decisions, never()).suggestionDecided(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void applyingPublishesOneAgreeingDecision(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            enable();

            service(harness).applyAISuggestion(server, REPORT, ACTOR);

            verify(decisions, times(1)).suggestionDecided(eq(REPORT), eq(PUNISHMENT_ID), eq(AiDecision.APPLIED), any());
            assertEquals(PUNISHMENT_ID, harness.stored(REPORT).getAiAnalysis().getPunishmentId());
        }
    }

    @SqlContractTest
    void dismissingASuggestionPublishesOneDisagreeingDecision(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            service(harness).dismissAISuggestion(server, REPORT, ACTOR);

            verify(decisions, times(1)).suggestionDecided(eq(REPORT), eq(null), eq(AiDecision.DISMISSED), any());
            verify(lifecycle, never()).pardonPunishment(any(), any(), any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void dismissingAnAutomatedActionPardonsItsPunishmentWithThePardonPermission(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, automaticallyApplied())) {
            when(punishments.findById(PUNISHMENT_ID)).thenReturn(Optional.of(automatedPunishment(false)));

            service(harness).dismissAISuggestion(server, REPORT, ACTOR);

            verify(modificationAuthorizer).requireMayPardon(server, ACTOR);
            verify(lifecycle).pardonPunishment(eq(server), eq(PUNISHMENT_ID), any(), any(),
                eq(AITicketAnalysisService.DISMISSED_AUTOMATED_REASON), eq(null));
            verify(decisions, never()).suggestionDecided(any(), any(), any(), any());
            assertTrue(harness.stored(REPORT).getAiAnalysis().isDismissed());
        }
    }

    @SqlContractTest
    void aDismissalNeverOverwritesADecisionMadeWhileItPardoned(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, automaticallyApplied())) {
            when(punishments.findById(PUNISHMENT_ID)).thenReturn(Optional.of(automatedPunishment(false)));
            doAnswer(invocation -> {
                harness.tickets().updateHeader(REPORT, harness.stored(REPORT).getVersion(), TicketHeaderPatch.builder().updatedAt(NOW)
                    .aiAnalysis(automaticallyApplied().withPunishment("P-AI-2")).build());
                return null;
            }).when(lifecycle).pardonPunishment(any(), any(), any(), any(), any(), any());

            assertRefused(AITicketAnalysisService.SUGGESTION_HANDLED,
                () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            assertFalse(harness.stored(REPORT).getAiAnalysis().isDismissed());
        }
    }

    @ExternalDialectTest
    void aDismissalNeverOverwritesAnApplyThatCommitsFirst(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            enable();
            AITicketAnalysisService service = service(harness);
            doAnswer(invocation -> {
                CompletableFuture.runAsync(() -> service.applyAISuggestion(server, REPORT, ACTOR), command -> Thread.ofPlatform().start(command))
                    .get(WAIT_SECONDS, TimeUnit.SECONDS);
                return null;
            }).when(decisions).suggestionDecided(any(), any(), eq(AiDecision.DISMISSED), any());

            assertRefused(AITicketAnalysisService.SUGGESTION_HANDLED, () -> service.dismissAISuggestion(server, REPORT, ACTOR));

            AIAnalysisResult stored = harness.stored(REPORT).getAiAnalysis();
            assertEquals("Moderator", stored.getAppliedBy());
            assertEquals(PUNISHMENT_ID, stored.getPunishmentId());
            assertFalse(stored.isDismissed());
        }
    }

    @SqlContractTest
    void dismissingAnAutomatedActionWithoutThePardonPermissionChangesNothing(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, automaticallyApplied())) {
            when(punishments.findById(PUNISHMENT_ID)).thenReturn(Optional.of(automatedPunishment(false)));
            doThrow(new ForbiddenException("denied")).when(modificationAuthorizer).requireMayPardon(server, ACTOR);

            assertThrows(ForbiddenException.class, () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            verify(lifecycle, never()).pardonPunishment(any(), any(), any(), any(), any(), any());
            assertFalse(harness.stored(REPORT).getAiAnalysis().isDismissed());
        }
    }

    @SqlContractTest
    void aConfirmedAutomatedActionCanNoLongerBeDismissed(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, automaticallyApplied())) {
            when(punishments.findById(PUNISHMENT_ID)).thenReturn(Optional.of(automatedPunishment(true)));

            assertRefused(AITicketAnalysisService.SUGGESTION_HANDLED,
                () -> service(harness).dismissAISuggestion(server, REPORT, ACTOR));

            verify(lifecycle, never()).pardonPunishment(any(), any(), any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aVoiceOnlyReportStoresNothingWhileItsTranscriptIsQueued(DialectTarget target) {
        try (TicketHarness harness = report(target, VOICE_REPORT, TicketCategory.PLAYER)) {
            VoiceFixture voice = voiceClip(harness, VOICE_REPORT);
            enableVoice(false);
            answerWith(voiceResponse("0.10", "V1", SUBJECT_LINE));

            service(harness).analyzeTicketAsync(server, VOICE_REPORT);

            assertNull(harness.stored(VOICE_REPORT).getAiAnalysis());
            verify(completer, never()).complete(any(), any(), any(), any());

            voice.transcribe(SUBJECT_LINE, 0.1);
            service(harness).analyzeTicketAsync(server, VOICE_REPORT);

            AIAnalysisResult stored = harness.stored(VOICE_REPORT).getAiAnalysis();
            assertNotNull(stored);
            assertFalse(stored.isRevised());
            assertEquals(List.of(CLIP + "/" + REPORTED), stored.getTranscribedTracks());
            verify(completer, times(1)).complete(any(), argThat(request -> request.user().contains(SUBJECT_LINE)), any(), any());
        }
    }

    @SqlContractTest
    void aVoiceOnlyReportIsAnalysedOnceItsOtherClipFailsToUpload(DialectTarget target) {
        try (TicketHarness harness = report(target, VOICE_REPORT, TicketCategory.PLAYER)) {
            VoiceFixture voice = voiceClip(harness, VOICE_REPORT);
            voice.startUpload(OTHER_CLIP);
            voice.attach(OTHER_CLIP, VOICE_REPORT);
            voice.transcribe(SUBJECT_LINE, 0.1);
            enableVoice(false);
            answerWith(voiceResponse("0.10", "V1", SUBJECT_LINE));

            service(harness).analyzeTicketAsync(server, VOICE_REPORT);
            assertNull(harness.stored(VOICE_REPORT).getAiAnalysis());

            voice.failUpload(OTHER_CLIP);
            service(harness).analyzeTicketAsync(server, VOICE_REPORT);

            assertEquals(List.of(CLIP + "/" + REPORTED), harness.stored(VOICE_REPORT).getAiAnalysis().getTranscribedTracks());
        }
    }

    @SqlContractTest
    void aMixedReportRunsOnChatAfterTheVoiceWaitAndIsRevisedOnceWhenTheTranscriptArrives(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            VoiceFixture voice = voiceClip(harness, REPORT);
            enableVoice(false);
            answerWith(response("0.10"));
            AITicketAnalysisService service = service(harness);

            service.analyzeTicketAsync(server, REPORT);
            assertNull(harness.stored(REPORT).getAiAnalysis());

            harness.database().clock().advance(AnalysisRound.VOICE_WAIT.plusMinutes(1));
            service.analyzeTicketAsync(server, REPORT);
            AIAnalysisResult first = harness.stored(REPORT).getAiAnalysis();
            assertNotNull(first);
            assertFalse(first.isRevised());
            assertEquals(List.of(), first.getTranscribedTracks());

            voice.transcribe(SUBJECT_LINE, 0.1);
            service.analyzeTicketAsync(server, REPORT);
            AIAnalysisResult revision = harness.stored(REPORT).getAiAnalysis();
            assertTrue(revision.isRevised());
            assertEquals(List.of(CLIP + "/" + REPORTED), revision.getTranscribedTracks());

            service.analyzeTicketAsync(server, REPORT);
            verify(completer, times(2)).complete(any(), any(), any(), any());
            verify(completer, times(1)).complete(any(), argThat(request -> request.user().contains(SUBJECT_LINE)), any(), any());
        }
    }

    @SqlContractTest
    void aDismissedSuggestionIsNeverRevised(DialectTarget target) {
        assertNoRevisionAfter(target, (harness, service) -> service.dismissAISuggestion(server, REPORT, ACTOR));
    }

    @SqlContractTest
    void anAppliedSuggestionIsNeverRevised(DialectTarget target) {
        assertNoRevisionAfter(target, (harness, service) -> service.applyAISuggestion(server, REPORT, ACTOR));
    }

    @SqlContractTest
    void aClosedReportIsNeverRevised(DialectTarget target) {
        assertNoRevisionAfter(target, (harness, service) -> staffClosesTheReport(harness));
    }

    @SqlContractTest
    void aRevisionIsDroppedWhenStaffCloseTheReportDuringTheModelCall(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            VoiceFixture voice = voiceClip(harness, REPORT);
            enableVoice(true);
            AITicketAnalysisService service = service(harness);
            AIAnalysisResult first = firstAnalysisOnChat(harness, service);

            voice.transcribe(SUBJECT_LINE, 0.1);
            answerAfter(() -> staffClosesTheReport(harness), voiceResponse("0.95", "V1", SUBJECT_LINE));
            service.analyzeTicketAsync(server, REPORT);

            Ticket stored = harness.stored(REPORT);
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertEquals(first.getCreatedAt(), stored.getAiAnalysis().getCreatedAt());
            assertFalse(stored.getAiAnalysis().isRevised());
            verifyNoPunishment();
        }
    }

    @SqlContractTest
    void aRevisionReplacesOnlyTheUndecidedAnalysisItWasBasedOn(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            enable();
            AIAnalysisResult revision = suggestion().toBuilder().analysis("revised").revised(true).build();
            AiAnalysisWriter writer = writer(harness);

            writer.record(server, REPORT, verdict(revision));
            writer.record(server, REPORT, verdict(revision), NOW.minusSeconds(1));
            assertEquals("violation", harness.stored(REPORT).getAiAnalysis().getAnalysis());

            writer.record(server, REPORT, verdict(revision), NOW);
            assertEquals("revised", harness.stored(REPORT).getAiAnalysis().getAnalysis());

            writer.record(server, REPORT, verdict(revision.toBuilder().analysis("third").build()), NOW);
            assertEquals("revised", harness.stored(REPORT).getAiAnalysis().getAnalysis());
        }
    }

    @SqlContractTest
    void aRevisionIsRefusedOnAClosedReport(DialectTarget target) {
        try (TicketHarness harness = chatReport(target, suggestion())) {
            enable();
            staffClosesTheReport(harness);

            writer(harness).record(server, REPORT, verdict(suggestion().toBuilder().analysis("revised").revised(true).build()), NOW);

            assertEquals("violation", harness.stored(REPORT).getAiAnalysis().getAnalysis());
        }
    }

    @SqlContractTest
    void aRevisionQuotingATrustedLineOfTheReportedPlayerIsActedOnWhenVoiceActionsAreAllowed(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            AIAnalysisResult revision = reviseWithVoice(harness, true, 0.1, voiceResponse("0.95", "V1", SUBJECT_LINE));

            assertTrue(revision.isRevised());
            assertTrue(revision.isWasAppliedAutomatically());
            assertEquals(TicketStatus.CLOSED, harness.stored(REPORT).getStatus());
            verify(lifecycle, times(1)).createAutomatedPunishment(any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aRevisionIsOnlySuggestedWhileVoiceActionsAreNotAllowed(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            AIAnalysisResult revision = reviseWithVoice(harness, false, 0.1, voiceResponse("0.95", "V1", SUBJECT_LINE));

            assertOnlySuggestedRevision(harness, revision);
        }
    }

    @SqlContractTest
    void aRevisionQuotingALineThatIsProbablyNotSpeechIsOnlySuggested(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            AIAnalysisResult revision = reviseWithVoice(harness, true, 0.7, voiceResponse("0.95", "V1", SUBJECT_LINE));

            assertOnlySuggestedRevision(harness, revision);
        }
    }

    @SqlContractTest
    void aRevisionQuotingOnlyTheChatOfAReportWithVoiceIsOnlySuggested(DialectTarget target) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            AIAnalysisResult revision = reviseWithVoice(harness, true, 0.1, response("0.95"));

            assertOnlySuggestedRevision(harness, revision);
        }
    }

    private void assertNoRevisionAfter(DialectTarget target, Decision decision) {
        try (TicketHarness harness = report(target, REPORT, TicketCategory.CHAT)) {
            VoiceFixture voice = voiceClip(harness, REPORT);
            enableVoice(false);
            AITicketAnalysisService service = service(harness);
            firstAnalysisOnChat(harness, service);

            decision.take(harness, service);
            voice.transcribe(SUBJECT_LINE, 0.1);
            service.analyzeTicketAsync(server, REPORT);

            assertFalse(harness.stored(REPORT).getAiAnalysis().isRevised());
            verify(completer, times(1)).complete(any(), any(), any(), any());
        }
    }

    @FunctionalInterface
    private interface Decision {
        void take(TicketHarness harness, AITicketAnalysisService service);
    }

    private AIAnalysisResult firstAnalysisOnChat(TicketHarness harness, AITicketAnalysisService service) {
        answerWith(response("0.10"));
        harness.database().clock().advance(AnalysisRound.VOICE_WAIT.plusMinutes(1));
        service.analyzeTicketAsync(server, REPORT);
        AIAnalysisResult first = harness.stored(REPORT).getAiAnalysis();
        assertNotNull(first);
        return first;
    }

    private AIAnalysisResult reviseWithVoice(TicketHarness harness, boolean voiceActions, double noSpeech, String answer) {
        VoiceFixture voice = voiceClip(harness, REPORT);
        enableVoice(voiceActions);
        AITicketAnalysisService service = service(harness);
        firstAnalysisOnChat(harness, service);
        voice.transcribe(SUBJECT_LINE, noSpeech);
        answerWith(answer);
        service.analyzeTicketAsync(server, REPORT);
        return harness.stored(REPORT).getAiAnalysis();
    }

    private void assertOnlySuggestedRevision(TicketHarness harness, AIAnalysisResult revision) {
        assertTrue(revision.isRevised());
        assertNotNull(revision.getSuggestedAction());
        assertFalse(revision.isWasAppliedAutomatically());
        assertEquals(TicketStatus.OPEN, harness.stored(REPORT).getStatus());
        verifyNoPunishment();
    }

    private TicketHarness report(DialectTarget target, String ticketId, TicketCategory category) {
        TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()));
        harness.insert(TicketHarness.ticket(ticketId)
            .type(category)
            .reportedPlayer("Player")
            .reportedPlayerUuid(REPORTED)
            .creatorUuid(REPORTER)
            .chatMessages(category == TicketCategory.CHAT ? List.of(new Ticket.ChatMessage("bad chat", NOW, "Player")) : List.of()));
        when(harness.staff().findByEmail(ACTOR))
            .thenReturn(Optional.of(Staff.builder().id("staff-1").username("Moderator").email(ACTOR).build()));
        return harness;
    }

    private static VoiceFixture voiceClip(TicketHarness harness, String ticketId) {
        VoiceFixture voice = new VoiceFixture(harness);
        voice.completeClip();
        voice.attachTo(ticketId);
        voice.queue();
        return voice;
    }

    private void enableVoice(boolean voiceActions) {
        when(settingsService.getAIModerationSettings(server)).thenReturn(settings(true, true).toBuilder()
            .analyzeVoiceReports(true)
            .allowAutomatedActionsFromVoice(voiceActions)
            .build());
    }

    private static String voiceResponse(String confidence, String ref, String quote) {
        return "{\"analysis\":\"violation\",\"confidence\":" + confidence + ",\"punishmentTypeId\":\"" + CHAT_ABUSE
            + "\",\"severity\":\"severe\",\"quotes\":[{\"ref\":\"" + ref + "\",\"text\":\"" + quote + "\"}]}";
    }

    private record VoiceFixture(TicketHarness harness, JooqVoiceClipRepository clips, JooqTicketMediaRepository media,
                                JooqTranscriptionJobRepository jobs, JooqVoiceTranscriptRepository transcripts) {
        private VoiceFixture(TicketHarness harness) {
            this(harness,
                new JooqVoiceClipRepository(harness.database().dsl(), harness.database().dialect(), harness.database().childRows()),
                new JooqTicketMediaRepository(harness.database().dsl(), harness.database().insertIfAbsent()),
                new JooqTranscriptionJobRepository(harness.database().dsl(), harness.database().insertIfAbsent()),
                new JooqVoiceTranscriptRepository(harness.database().dsl(), harness.database().upserts(), harness.database().jsonColumns()));
        }

        private void startUpload(String clipId) {
            harness.database().unitOfWork().write(() -> clips.insert(VoiceClip.builder()
                .id(clipId)
                .targetUuid(REPORTED)
                .serverName("survival")
                .storageKey("modl_instance/voice/" + clipId + ".modlvoice")
                .status(MediaStatus.PENDING)
                .uploaderScope(ServerKeyScope.FULL)
                .reason(VoiceClipReason.REPORT)
                .requesterKind(CaptureRequesterKind.CORE)
                .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
                .createdAt(NOW)
                .build()));
        }

        private void failUpload(String clipId) {
            MediaUploadClaim claim = new MediaUploadClaim(clipId, NOW.plusSeconds(120));
            harness.database().unitOfWork().write(() -> {
                clips.claimUpload(claim, NOW);
                clips.failUpload(claim);
            });
        }

        private void completeClip() {
            startUpload(CLIP);
            MediaUploadClaim claim = new MediaUploadClaim(CLIP, NOW.plusSeconds(120));
            harness.database().unitOfWork().write(() -> {
                clips.claimUpload(claim, NOW);
                clips.completeUpload(claim, new UploadedFile("modl_instance/voice/" + CLIP + ".modlvoice", 900),
                    new ValidatedVoiceClip("a".repeat(64), NOW.minusMillis(2_000), 2_000, 1, List.of(
                        new VoiceClipSpeaker(0, REPORTED, VoiceSpeakerRole.TARGET, 1_500),
                        new VoiceClipSpeaker(1, REPORTER, VoiceSpeakerRole.REPORTER, 400)), null));
            });
        }

        private void attachTo(String ticketId) {
            attach(CLIP, ticketId);
        }

        private void attach(String clipId, String ticketId) {
            harness.database().unitOfWork().write(() -> media.attach(new TicketMedia(ticketId, MediaKind.VOICE, clipId, NOW)));
        }

        private void queue() {
            harness.database().unitOfWork().write(() -> jobs.enqueue(TranscriptionJobs.queued(CLIP_JOB, CLIP, 0, TranscriptionLane.REPORT,
                TranscriptionRequester.REPORT, REPORTER, false, NOW)));
        }

        private void transcribe(String text, double noSpeech) {
            Instant now = harness.database().clock().instant();
            harness.database().unitOfWork().write(() -> {
                jobs.claim(jobs.findById(CLIP_JOB).orElseThrow(), now.plusSeconds(300), now);
                transcripts.save(new VoiceTranscript(CLIP, 0, "speaches", "whisper", "en", true, true, false, false,
                    List.of(new TranscriptLine(0, 200, 1_400, text, noSpeech, false, false)), now));
                jobs.finish(CLIP_JOB, 1, new TranscriptionJobRepository.Settlement(TranscriptionJobStatus.DONE, "speaches", "whisper", null,
                    1_500), now);
            });
        }
    }

    private void staffClosesTheReport(TicketHarness harness) {
        harness.reportCloser().closeForAction(server, REPORT,
            TicketHarness.reply(STAFF_CLOSE_REPLY).name("Staff").type("staff").staff(true).build());
    }

    private void verifyNoPunishment() {
        verify(lifecycle, never()).createAutomatedPunishment(any(), any(), any(), any());
        verify(lifecycle, never()).createSuggestedPunishment(any(), any(), any(), any());
    }

    private void assertNeverActedOn(TicketHarness harness) {
        Ticket stored = harness.stored(REPORT);
        assertTrue(stored.getAiAnalysis() == null || !stored.getAiAnalysis().isWasAppliedAutomatically());
        assertEquals(TicketStatus.OPEN, stored.getStatus());
        verifyNoPunishment();
    }

    private void assertOnlySuggested(TicketHarness harness) {
        assertOnlyRecorded(harness);
        verifyNoPunishment();
    }

    private static void assertOnlyRecorded(TicketHarness harness) {
        Ticket stored = harness.stored(REPORT);
        assertNotNull(stored.getAiAnalysis());
        assertFalse(stored.getAiAnalysis().isWasAppliedAutomatically());
        assertEquals(TicketStatus.OPEN, stored.getStatus());
    }

    private void punishedPlayer() {
        when(players.findByMinecraftUuid(REPORTED)).thenReturn(Optional.of(Player.builder().id("player-1").build()));
        when(lifecycle.createAutomatedPunishment(any(), any(), any(), any())).thenAnswer(invocation -> {
            when(punishments.findByPlayer("player-1")).thenReturn(List.of(automatedPunishment(false).punishment()));
            return PUNISHMENT_ID;
        });
    }

    private void failWith(AiFailureKind kind) {
        when(completer.complete(any(), any(), any(), any()))
            .thenReturn(new AiOutcome.Failed(AiCallFailure.of(kind), CONNECTION.provider().initialShape()));
    }

    private TicketHarness chatReport(DialectTarget target, AIAnalysisResult analysis) {
        TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()));
        harness.insert(TicketHarness.ticket(REPORT)
            .type(TicketCategory.CHAT)
            .reportedPlayer("Player")
            .reportedPlayerUuid(REPORTED)
            .aiAnalysis(analysis)
            .chatMessages(List.of(new Ticket.ChatMessage("bad chat", NOW, "Player"))));
        when(harness.staff().findByEmail(ACTOR))
            .thenReturn(Optional.of(Staff.builder().id("staff-1").username("Moderator").email(ACTOR).build()));
        return harness;
    }

    private void answer(String confidence) {
        enable();
        answerWith(response(confidence));
    }

    private void answerWith(String text) {
        when(completer.complete(any(), any(), any(), any())).thenReturn(completed(text));
    }

    private void answerAfter(Runnable meanwhile, String text) {
        Answer<AiOutcome> answer = invocation -> {
            meanwhile.run();
            return completed(text);
        };
        when(completer.complete(any(), any(), any(), any())).thenAnswer(answer);
    }

    private static AiOutcome completed(String text) {
        return new AiOutcome.Completed(text, CONNECTION.provider().initialShape(), null);
    }

    private static AiConnectionState readyState() {
        return new AiConnectionState(AiConnectionState.Readiness.READY, CONNECTION.provider(),
            Optional.of(CONNECTION.withShape(CONNECTION.provider().initialShape())), CapabilityEnvironment.Managed.NONE,
            AiUsageLimits.DEFAULTS);
    }

    private void enable() {
        when(settingsService.getAIModerationSettings(server)).thenReturn(settings(true, true));
    }

    private static AIModerationSettings settings(boolean automatedActions, boolean typeEnabled) {
        return AIModerationSettings.builder()
            .enableAIReview(true)
            .enableAutomatedActions(automatedActions)
            .aiPunishmentConfigs(Map.of(
                String.valueOf(CHAT_ABUSE), config(CHAT_ABUSE, "Chat Abuse", typeEnabled),
                String.valueOf(MANUAL_BAN), config(MANUAL_BAN, "Manual Ban", true)))
            .build();
    }

    private static String response(String confidence) {
        return response(confidence, CHAT_ABUSE);
    }

    private static String response(String confidence, int typeOrdinal) {
        return response(confidence, typeOrdinal, "bad chat");
    }

    private static String response(String confidence, int typeOrdinal, String quote) {
        return "{\"analysis\":\"violation\",\"confidence\":" + confidence + ",\"punishmentTypeId\":\"" + typeOrdinal
            + "\",\"severity\":\"severe\",\"quotes\":[{\"ref\":\"L1\",\"text\":\"" + quote + "\"}]}";
    }

    private static ModerationVerdict verdict(AIAnalysisResult result) {
        ReportEvidence evidence = new ReportEvidenceAssembler().assemble(Ticket.builder().id(REPORT).type(TicketCategory.CHAT)
            .reportedPlayer("Player").chatMessages(List.of(new Ticket.ChatMessage("bad chat", NOW, "Player"))).build());
        List<EvidenceLine> quoted = evidence.lines();
        return new ModerationVerdict(result, quoted, evidence);
    }

    private static PunishmentRecord automatedPunishment(boolean confirmed) {
        Punishment punishment = new Punishment();
        punishment.setId(PUNISHMENT_ID);
        punishment.setTypeOrdinal(CHAT_ABUSE);
        punishment.setIssuerName(AiAnalysisWriter.AI_MODERATOR);
        punishment.setIssuerKind(PunishmentIssuerKind.AUTOMATED);
        punishment.setIssued(NOW);
        punishment.setAttachedTicketIds(List.of(REPORT));
        if (confirmed) {
            punishment.setModifications(List.of(new PunishmentModification("m1", PunishmentModificationType.AUTOMATED_CONFIRMED.name(),
                NOW, "Staff", null, "", null, null, null)));
        }
        return new PunishmentRecord("player-1", REPORTED, "Player", punishment, 1);
    }

    private static AIAnalysisResult automaticallyApplied() {
        return suggestion().appliedAutomaticallyBy(AiAnalysisWriter.AI_MODERATOR).withPunishment(PUNISHMENT_ID);
    }

    private static AIModerationSettings.AIPunishmentConfig config(int ordinal, String name, boolean enabled) {
        return AIModerationSettings.AIPunishmentConfig.builder().id(String.valueOf(ordinal)).name(name).enabled(enabled).build();
    }

    private static AIAnalysisResult suggestion() {
        return suggestion(CHAT_ABUSE);
    }

    private static AIAnalysisResult suggestion(int typeOrdinal) {
        return AIAnalysisResult.builder()
            .analysis("violation")
            .suggestedAction(new AIAnalysisResult.SuggestedAction(typeOrdinal, "severe"))
            .createdAt(NOW)
            .build();
    }

    private AITicketAnalysisService service(TicketHarness harness) {
        return service(harness, runtime());
    }

    private AITicketAnalysisService service(TicketHarness harness, AiRuntimeState runtime) {
        Clock clock = harness.database().clock();
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), clock);
        return new AITicketAnalysisService(connections, completer, guard, runtime, new ReportAnalysisPriority(), settingsService, new AiPunishmentEligibility(types),
            new ReportEvidenceAssembler(), voiceLoader(harness), new ModerationPromptBuilder(), new AiAnalysisResponseParser(), writer(harness),
            harness.tickets(), found -> found.stream().map(Ticket::getId).filter(automodTicketIds::contains).collect(Collectors.toSet()),
            punishments, lifecycle, modificationAuthorizer, decisions, attempts, new IssuerNameResolver(harness.staff()),
            changeAuthorizer, harness.database().unitOfWork(), clock);
    }

    private ReportVoiceLoader voiceLoader(TicketHarness harness) {
        VoiceFixture voice = new VoiceFixture(harness);
        VoiceClipSnapshots snapshots = new VoiceClipSnapshots(voice.clips(), harness.database().unitOfWork());
        return new ReportVoiceLoader(voice.media(), new ClipTranscripts(voice.transcripts(), voice.jobs(), snapshots),
            new VoicePlayerNames(players), harness.database().unitOfWork());
    }

    private static void assertRefused(String machineCode, Executable action) {
        BaseApplicationException refusal = assertThrows(BaseApplicationException.class, action);
        assertEquals(machineCode, refusal.getMachineCode());
    }

    private AiAnalysisWriter writer(TicketHarness harness) {
        return new AiAnalysisWriter(harness.tickets(), settingsService, new AiPunishmentEligibility(types), lifecycle, types, players,
            playerLock, new PunishedOffences(punishments), harness.reportCloser(), harness.panelInvalidation(), harness.database().unitOfWork(), harness.database().clock());
    }

    private AiRuntimeState runtime() {
        return new AiRuntimeState(ledger, Clock.systemUTC());
    }

    private AiRuntimeState halfOpenRuntime() {
        MutableClock clock = new MutableClock(NOW);
        AiRuntimeState runtime = new AiRuntimeState(ledger, clock);
        runtime.recordFailure(AiFailureKind.AUTH);
        clock.advance(PAUSE_OVER);
        return runtime;
    }
}
