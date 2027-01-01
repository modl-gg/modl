package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.KICK;
import static gg.modl.backend.punishment.repository.PunishmentStore.change;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.LifecycleHarness.ACTING_EMAIL;
import static gg.modl.backend.punishment.service.LifecycleHarness.NOW;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_ID;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_UUID;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CONFIGURED;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.SINGLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.data.PunishmentOperationResult;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.dto.request.CreateEvidenceRequest;
import gg.modl.backend.punishment.dto.request.CreateNoteRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.MinecraftCreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ModifyPunishmentTicketsRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.punishment.view.PunishmentMapper;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.webhook.WebhookEvent;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class PunishmentLifecycleServiceTest {
    private static final PunishmentIssuer MOD = PunishmentIssuer.staff("Mod", null);
    private static final long HOUR = 3_600_000L;
    private static final long OVER_LIMIT = RequestValidationLimits.PUNISHMENT_DURATION_MAX_MS + 1;
    private static final PunishmentIssuer SESSION_ISSUER = PunishmentIssuer.staff("SessionStaff", "staff-session");
    private static final AddReplyRequest APPEAL_REPLY = new AddReplyRequest(new TicketAuthor("Mod", null), "We reviewed your appeal.", null, null, null);

    private final LifecycleHarness harness = new LifecycleHarness();
    private final Server server = TestServers.server("server", "admin@example.com");

    @Test
    void acknowledgementStartsThePunishment() {
        harness.store(draft("PUNISH01", BAN, HOUR, null, PunishmentStatus.UNSTARTED));
        when(harness.punishments.markStarted("PUNISH01", NOW)).thenReturn(true).thenReturn(false);

        PunishmentOperationResult result = harness.lifecycle.acknowledgePunishment(server, PLAYER_UUID, "PUNISH01", true);

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        assertThat(result.message()).isEqualTo("Punishment acknowledged");
        harness.lifecycle.acknowledgePunishment(server, PLAYER_UUID, "PUNISH01", true);
        verify(harness.realtime, times(1)).punishmentDetailsChanged(eq(server),
            argThat(changed -> changed.punishment().getId().equals("PUNISH01")));
    }

    @Test
    void aSecondAcknowledgementIsANoOp() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        PunishmentOperationResult result = harness.lifecycle.acknowledgePunishment(server, PLAYER_UUID, "PUNISH01", true);

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(result.message()).isEqualTo("Punishment already acknowledged");
        verifyNoInteractions(harness.realtime);
    }

    @Test
    void toggleRejectsAnUnknownOption() {
        PunishmentOperationResult result = harness.mutations.toggleOption(server, "PUNISH01", "UNKNOWN", true, "Mod", null, Shortenings.PERMITTED);

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.INVALID_REQUEST);
        assertThat(result.message()).isEqualTo("Invalid option");
        verifyNoInteractions(harness.punishments);
    }

    @Test
    void aCollidingShortIdIsRegenerated() {
        doReturn(false)
            .doAnswer(call -> {
                harness.store(call.getArgument(1));
                return true;
            })
            .when(harness.punishments).insertIfAbsent(anyString(), any(), any());

        String id = harness.issueFromPanel(server, MOD, request(BAN, null, null, null));

        verify(harness.punishments, times(2)).insertIfAbsent(eq(PLAYER_ID), any(), any());
        assertThat(id).matches("[A-Z]{8}");
    }

    @Test
    void thePanelIssuerSignsThePunishmentItsNotesAndItsEvidence() {
        CreatePunishmentRequest forged = new CreatePunishmentRequest("Owner", "staff-victim", PunishmentIssuerKind.STAFF, BAN,
            List.of(new CreateNoteRequest("a note")),
            List.of(new CreateEvidenceRequest("proof", "text", null, null, null, null)),
            null, null, null, null, "Cheating", null);

        harness.issueFromPanel(server, SESSION_ISSUER, forged);

        Punishment created = harness.inserted();
        assertThat(created.getIssuerId()).isEqualTo("staff-session");
        assertThat(created.getIssuerName()).isNull();
        assertThat(created.data().reason()).isEqualTo("Cheating");
        assertThat(created.getNotes()).extracting(PunishmentNote::text).doesNotContain("Cheating");
        assertThat(created.getNotes()).hasSize(1).allSatisfy(note -> {
            assertThat(note.issuerId()).isEqualTo("staff-session");
            assertThat(note.issuerName()).isNull();
        });
        assertThat(created.getEvidence()).singleElement().satisfies(evidence -> {
            assertThat(evidence.uploadedById()).isEqualTo("staff-session");
            assertThat(evidence.uploadedBy()).isNull();
        });
    }

    @Test
    void anIssuerWithoutAStaffRecordStoresTheSessionName() {
        harness.issueFromPanel(server, PunishmentIssuer.staff("Admin", null),
            new CreatePunishmentRequest("Mallory", "staff-victim", PunishmentIssuerKind.STAFF, BAN, null, null, null, null, null, null, "Cheating", null));

        assertThat(harness.inserted().getIssuerId()).isNull();
        assertThat(harness.inserted().getIssuerName()).isEqualTo("Admin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Unstarted", "Pardoned", "active", "a status that is far longer than the column"})
    void noClientCanSetAStatusThatIsNotAnOffenseLevel(String status) {
        CreatePunishmentRequest forged = new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, null, null, null, null, status,
            Map.of("status", status), "Cheating", null);

        harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, BAN, "Cheating", null, Map.of("status", status), null, null, null, status, true));
        assertThat(harness.inserted().data().status()).isEqualTo(PunishmentStatus.UNSTARTED);

        harness.issueFromPanel(server, SESSION_ISSUER, forged);
        assertThat(harness.inserted().data().status()).isNull();
        assertThat(PunishmentState.activeUntil(harness.inserted())).isEqualTo(PunishmentState.MAX);
    }

    @Test
    void thePanelCannotMarkAPunishmentAiGeneratedOrPending() {
        harness.issueFromPanel(server, SESSION_ISSUER, request(BAN, null, Map.of(
            PunishmentData.AI_GENERATED, true, PunishmentData.PENDING_ACKNOWLEDGEMENT, true, PunishmentData.SILENT, true), null));

        assertThat(harness.inserted().data().asMap())
            .doesNotContainKeys(PunishmentData.AI_GENERATED, PunishmentData.PENDING_ACKNOWLEDGEMENT)
            .containsEntry(PunishmentData.SILENT, true);
        assertThat(harness.inserted().data().status()).isNull();
    }

    @Test
    void aMinecraftClientCannotMarkAPunishmentAiGenerated() {
        harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(PLAYER_UUID.toString(), "Mod", null,
            BAN, "Cheating", null, Map.of(PunishmentData.AI_GENERATED, true, PunishmentData.SILENT, true), null, null, null, null, true));

        assertThat(harness.inserted().data().asMap())
            .doesNotContainKey(PunishmentData.AI_GENERATED)
            .containsEntry(PunishmentData.SILENT, true);
    }

    @Test
    void bothAiPathsMarkThePunishmentAiGeneratedAndLeaveItsReportOpen() {
        harness.lifecycle.createSuggestedPunishment(server, PLAYER_UUID, ACTING_EMAIL, attaching(List.of("T-1")));
        assertThat(harness.inserted().data().asMap()).containsEntry(PunishmentData.AI_GENERATED, true);
        assertThat(harness.inserted().getAttachedTicketIds()).containsExactly("T-1");

        harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID, attaching(List.of("T-2")), PunishmentDurationCap.NONE);
        assertThat(harness.inserted().data().asMap()).containsEntry(PunishmentData.AI_GENERATED, true);
        assertThat(harness.inserted().getAttachedTicketIds()).containsExactly("T-2");
        verifyNoInteractions(harness.tickets);
    }

    @Test
    void anAutomatedPunishmentNeverQueuesWhileAnAppliedSuggestionDoes() {
        when(harness.punishments.findByPlayer(PLAYER_ID)).thenReturn(List.of(banned("EXISTING")));

        assertThatThrownBy(() -> harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID,
            request(BAN, null, null, null), PunishmentDurationCap.NONE))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentLifecycleService.ALREADY_IN_FORCE));
        verify(harness.punishments, never()).insertIfAbsent(anyString(), any(), any());
        verifyNoInteractions(harness.webhooks, harness.logs);

        harness.lifecycle.createSuggestedPunishment(server, PLAYER_UUID, ACTING_EMAIL, request(BAN, null, null, null));

        assertThat(harness.inserted().data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
    }

    @Test
    void aClientFlagThatIsNotABooleanIsDropped() {
        harness.issueFromPanel(server, MOD,
            request(BAN, null, Map.of(PunishmentData.SILENT, "yes", PunishmentData.WIPE_AFTER_EXPIRY, true), null));

        assertThat(harness.inserted().data().asMap())
            .containsEntry(PunishmentData.SILENT, false)
            .containsEntry(PunishmentData.WIPE_AFTER_EXPIRY, true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aPunishmentThatSaysNothingAboutSilenceIsStoredWithTheSettingWhoeverIssuesIt(boolean silentByDefault) {
        harness.types.silentByDefault(silentByDefault);
        List<Runnable> issuers = List.of(
            () -> harness.issueFromPanel(server, MOD, request(BAN, null, null, null)),
            () -> harness.lifecycle.createMinecraftPunishment(server, fromGame(null)),
            () -> harness.lifecycle.createSuggestedPunishment(server, PLAYER_UUID, ACTING_EMAIL, request(BAN, null, null, null)),
            () -> harness.lifecycle.createAutomatedPunishment(server, PLAYER_UUID, request(BAN, null, null, null),
                PunishmentDurationCap.NONE));

        for (Runnable issue : issuers) {
            issue.run();
            assertThat(harness.inserted().data().asMap()).containsEntry(PunishmentData.SILENT, silentByDefault);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
        "false, NULL, false", "false, false, false", "false, true, true",
        "true, NULL, true", "true, false, true", "true, true, true"
    }, nullValues = "NULL")
    void aPunishmentStartsSilentWhenTheNetworkOrItsTypeIsSilentByDefault(boolean network, Boolean type, boolean expected) {
        harness.types.silentByDefault(network);
        harness.types.silentByDefault(BAN, type);

        harness.issueFromPanel(server, MOD, request(BAN, null, null, null));

        assertThat(harness.inserted().data().asMap()).containsEntry(PunishmentData.SILENT, expected);
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    void aChosenSilenceWinsOverTheSetting(boolean silentByDefault, boolean chosen) {
        harness.types.silentByDefault(silentByDefault);
        harness.types.silentByDefault(BAN, silentByDefault);

        harness.issueFromPanel(server, MOD, request(BAN, null, Map.of(PunishmentData.SILENT, chosen), null));
        assertThat(harness.inserted().data().silent()).isEqualTo(chosen);

        harness.lifecycle.createMinecraftPunishment(server, fromGame(Map.of(PunishmentData.SILENT, chosen)));
        assertThat(harness.inserted().data().silent()).isEqualTo(chosen);
    }

    @Test
    void optionsNothingActsOnAreNotStored() {
        harness.issueFromPanel(server, SESSION_ISSUER,
            request(BAN, null, Map.of("banLinkedAccounts", true, "kickSameIP", true, "altBlocking", true), null));

        assertThat(harness.inserted().data().asMap())
            .doesNotContainKeys("banLinkedAccounts", "kickSameIP")
            .containsEntry("altBlocking", true);
    }

    @Test
    void withoutASelectionTheBackendDerivesTheLevelDurationAndStatus() {
        CreatePunishmentRequest nothingSelected = new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, SINGLE, null, null, null, null,
            null, null, "Bad skin", null);

        harness.issueFromPanel(server, SESSION_ISSUER, nothingSelected);

        assertThat(harness.inserted().data().severity()).isEqualTo("single");
        assertThat(harness.inserted().data().offenseLevel()).isEqualTo("first");
        assertThat(harness.inserted().data().status()).isEqualTo("low");
        assertThat(harness.inserted().data().duration()).isEqualTo(PunishmentTypesFixture.SINGLE_FIRST);
    }

    @Test
    void aDerivedOffenseLevelSurvivesTheQueueStatus() {
        when(harness.punishments.findByPlayer(PLAYER_ID)).thenReturn(List.of(banned("EXISTING")));

        harness.issueFromPanel(server, SESSION_ISSUER, request(CONFIGURED, "severe", null, null));

        assertThat(harness.inserted().data().offenseLevel()).isEqualTo("first");
        assertThat(harness.inserted().data().duration()).isEqualTo(PunishmentTypesFixture.SEVERE_FIRST);
        assertThat(harness.inserted().data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"low", "lenient", "regular", "normal", "severe", "aggravated", "single", "LOW", "Lenient"})
    void everySeverityARealClientSendsIsAccepted(String severity) {
        harness.issueFromPanel(server, MOD, request(CONFIGURED, severity, null, null));

        assertThat(harness.inserted().data().severity()).isEqualTo(severity);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "high", "critical", "lenient ", "severe; the player repeatedly ignored several warnings"})
    void anUnknownSeverityFromABodyAStructOrAnAiAnswerIsRejected(String severity) {
        assertInvalid(request(CONFIGURED, severity, null, null));
        assertInvalid(request(CONFIGURED, null, Map.of("severity", severity), null));
        verifyNoInteractions(harness.punishments);
    }

    @Test
    void anEntryInDataOfTheWrongKindIsRefusedBeforeAnyWrite() {
        for (Map<String, Object> data : List.<Map<String, Object>>of(
            Map.of("severity", 3.0),
            Map.of("reason", Map.of("text", "Cheating")),
            Map.of("duration", "3600000"),
            Map.of("duration", 1.5),
            Map.of("duration", -1.0),
            Map.of("duration", 1e300))) {
            assertThatThrownBy(() -> harness.issueFromPanel(server, MOD, request(BAN, null, data, null)))
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo("INVALID_ARGUMENT"))
                .hasMessageContaining("data." + data.keySet().iterator().next());
        }
        verifyNoInteractions(harness.punishments);
    }

    @Test
    void aScriptMayPutTheTermsIntoDataAndTheTypedFieldsWin() {
        Map<String, Object> data = Map.of("severity", "severe", "reason", "Spoken in data", "duration", (double) HOUR);

        harness.issueFromPanel(server, MOD, new CreatePunishmentRequest(
            null, null, PunishmentIssuerKind.STAFF, CONFIGURED, null, null, null, null, null, data, " ", null));
        assertThat(harness.inserted().data().severity()).isEqualTo("severe");
        assertThat(harness.inserted().data().reason()).isEqualTo("Spoken in data");
        assertThat(harness.inserted().data().duration()).isEqualTo(HOUR);

        harness.issueFromPanel(server, MOD, request(CONFIGURED, "lenient", data, 2 * HOUR));
        assertThat(harness.inserted().data().severity()).isEqualTo("lenient");
        assertThat(harness.inserted().data().reason()).isEqualTo("Rule broken");
        assertThat(harness.inserted().data().duration()).isEqualTo(2 * HOUR);
    }

    @Test
    void aSeverityKeepsItsConfiguredLengthBesideADurationInData() {
        harness.issueFromPanel(server, MOD, request(CONFIGURED, "severe", Map.of("duration", 0), null));

        assertThat(harness.inserted().data().duration()).isEqualTo(PunishmentTypesFixture.SEVERE_FIRST);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -86_400_000L, Long.MIN_VALUE})
    void zeroAndNegativeCreationDurationsArePermanent(long duration) {
        harness.issueFromPanel(server, SESSION_ISSUER, request(CONFIGURED, "severe", null, duration));

        Punishment created = harness.inserted();
        assertThat(PunishmentState.activeUntil(created)).isEqualTo(PunishmentState.MAX);
        assertThat(Optional.ofNullable(created.data().duration()))
            .isEqualTo(duration == 0 ? Optional.empty() : Optional.of(duration));
        assertThat(created.data().reason()).isEqualTo("Rule broken");
        assertThat(created.getNotes()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -86_400_000L})
    void zeroAndNegativeDurationChangesArePermanent(long duration) {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        assertThat(harness.mutations.changeDuration(server, "PUNISH01", duration, "Mod", null, Shortenings.PERMITTED, null).success()).isTrue();

        ArgumentCaptor<PunishmentModification> modification = ArgumentCaptor.forClass(PunishmentModification.class);
        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4), modification.capture(),
            eq(PunishmentPatch.builder().duration(duration).build()), any());
        Punishment changed = draft("PUNISH01", BAN, HOUR, NOW, null);
        changed.getModifications().add(modification.getValue());
        assertThat(PunishmentState.activeUntil(changed)).isEqualTo(PunishmentState.MAX);
    }

    @Test
    void durationAloneCannotShortenOnAnyRoute() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        assertThatThrownBy(() -> harness.mutations.changeDuration(server, "PUNISH01", 60_000L, "Mod", null, Shortenings.REFUSED, null))
            .isInstanceOfSatisfying(ForbiddenException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentShortening.NEEDS_PARDON));
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Mod", null, 60_000L, null, "APPEAL-1"), Shortenings.REFUSED))
            .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Mod", null, 60_000L, null, null), Shortenings.REFUSED))
            .isInstanceOf(ForbiddenException.class);
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
    }

    @Test
    void durationAloneMayLengthen() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        assertThat(harness.mutations.changeDuration(server, "PUNISH01", 2 * HOUR, "Mod", null, Shortenings.REFUSED, null).success())
            .isTrue();
        assertThat(harness.mutations.changeDuration(server, "PUNISH01", null, "Mod", null, Shortenings.REFUSED, null).success())
            .isTrue();
    }

    @ParameterizedTest
    @ValueSource(longs = {3_600_000L, 7_200_000L, 0L})
    void anAppealReductionThatDoesNotEndEarlierIsRefusedBeforeAnyWrite(long effectiveDuration) {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Mod", null, effectiveDuration, null, "APPEAL-1"),
            Shortenings.PERMITTED))
            .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getMachineCode())
                .isEqualTo(PunishmentMutationService.APPEAL_REDUCTION_NOT_SHORTER));
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verifyNoInteractions(harness.appeals);
    }

    @ParameterizedTest
    @CsvSource({
        "MANUAL_DURATION_CHANGE, NULL",
        "APPEAL_DURATION_CHANGE, APPEAL-1"
    })
    void aDurationChangeWithoutANewDurationIsRefusedBeforeAnyWrite(PunishmentModificationType type, String appealTicketId) {
        harness.store(draft("PUNISH01", BAN, 2 * HOUR, NOW, null));

        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(type, "Mod", null, null, "Reviewed", "NULL".equals(appealTicketId) ? null : appealTicketId),
            Shortenings.PERMITTED))
            .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getMachineCode())
                .isEqualTo("INVALID_ARGUMENT"));
        verifyNoInteractions(harness.punishments);
        verifyNoInteractions(harness.appeals);
    }

    @Test
    void anExplicitPermanentDurationChangeIsRecordedAsSent() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Mod", null, 0L, "Reviewed", null), Shortenings.REFUSED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4),
            argThat(modification -> modification.effectiveDuration() == 0L),
            eq(PunishmentPatch.builder().duration(0L).build()), any());
    }

    @Test
    void anAppealReductionThatEndsEarlierIsRecorded() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Mod", null, 60_000L, null, "APPEAL-1"),
            Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), anyInt(),
            argThat(modification -> modification.type().equals("APPEAL_DURATION_CHANGE")), any(), any());
    }

    @Test
    void aMissingNewDurationIsStoredAsMinusOne() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        harness.mutations.changeDuration(server, "PUNISH01", null, "Mod", null, Shortenings.PERMITTED, null);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4),
            argThat(modification -> modification.effectiveDuration() == -1L),
            eq(PunishmentPatch.builder().duration(-1L).build()), any());
    }

    @Test
    void theReasonOfADurationChangeIsStoredAndAMissingOneStaysEmpty() {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        harness.mutations.changeDuration(server, "PUNISH01", 2 * HOUR, "Mod", null, Shortenings.PERMITTED, "Bulk review");
        harness.mutations.changeDuration(server, "PUNISH01", 3 * HOUR, "Mod", null, Shortenings.PERMITTED, null);

        ArgumentCaptor<PunishmentModification> changes = ArgumentCaptor.forClass(PunishmentModification.class);
        verify(harness.punishments, times(2)).appendModification(eq("PUNISH01"), eq(4), changes.capture(), any(), eq(List.of()));
        assertThat(changes.getAllValues()).extracting(PunishmentModification::reason).containsExactly("Bulk review", "");
    }

    private static Stream<Punishment> endedPunishments() {
        Punishment pardoned = draft("PARDONED", BAN, HOUR, NOW, null);
        pardoned.getModifications().add(change("M1", "MANUAL_PARDON", NOW, null));
        Punishment rolledBack = draft("ROLLBACK", BAN, HOUR, NOW, null);
        rolledBack.getModifications().add(change("M1", "ROLLBACK", NOW, null));
        return Stream.of(
            draft("KICKKICK", KICK, null, NOW, null),
            pardoned,
            rolledBack,
            draft("EXPIRED1", BAN, HOUR, NOW.minusMillis(2 * HOUR), null));
    }

    @ParameterizedTest
    @MethodSource("endedPunishments")
    void anEndedPunishmentKeepsItsLength(Punishment ended) {
        String id = ended.getId();
        harness.store(ended);

        PunishmentOperationResult refused =
            harness.mutations.changeDuration(server, id, 9 * HOUR, "Mod", null, Shortenings.PERMITTED, null);

        assertThat(refused.status()).isEqualTo(PunishmentOperationStatus.ENDED);
        assertThat(refused.success()).isFalse();
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, id,
            new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Mod", null, 9 * HOUR, null, null),
            Shortenings.PERMITTED))
            .isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getMachineCode()).isEqualTo(PunishmentOperationResult.ENDED_CODE));
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, id,
            new AddModificationRequest(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Mod", null, 9 * HOUR, null, "APPEAL-1"),
            Shortenings.PERMITTED))
            .isInstanceOfSatisfying(ValidationException.class, notShorter -> assertThat(notShorter.getMachineCode())
                .isEqualTo(PunishmentMutationService.APPEAL_REDUCTION_NOT_SHORTER));
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verifyNoInteractions(harness.realtime, harness.appeals);
    }

    @Test
    void aPunishmentThatHasNotStartedCanBeChanged() {
        harness.store(draft("QUEUED01", BAN, HOUR, null, PunishmentStatus.UNSTARTED));
        harness.store(draft("WAITING1", BAN, HOUR, null, null));

        for (String id : List.of("QUEUED01", "WAITING1")) {
            assertThat(harness.mutations.changeDuration(server, id, 9 * HOUR, "Mod", null, Shortenings.PERMITTED, null).success())
                .isTrue();
            verify(harness.punishments).appendModification(eq(id), eq(4), any(), any(), any());
        }
    }

    @Test
    void theThousandYearBoundHoldsOnEveryRouteWithoutBeanValidation() {
        assertInvalid(request(BAN, null, null, OVER_LIMIT));
        assertInvalid(request(BAN, null, Map.of("duration", (double) OVER_LIMIT * 2), null));
        assertThatThrownBy(() -> harness.issueFromPanel(server, SESSION_ISSUER,
            request(BAN, null, null, OVER_LIMIT))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, BAN, "Reason", OVER_LIMIT, null, null, null, null, null, true)))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> harness.mutations.changeDuration(server, "PUNISH01", OVER_LIMIT, "Mod", null, Shortenings.PERMITTED, null))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Mod", null, OVER_LIMIT, null, null), Shortenings.PERMITTED))
            .isInstanceOf(ValidationException.class);
        verifyNoInteractions(harness.punishments);
    }

    @Test
    void aPluginPunishmentWithoutAnIssuerIsRefusedInsteadOfTrustedAsConsole() {
        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, BAN, "Reason", null, null, null, null, null, null, null)))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(MinecraftIssuer.ISSUER_REQUIRED));
        verifyNoInteractions(harness.punishments, harness.issuerAuthorizer);
    }

    @Test
    void aPluginPunishmentIsAuthorizedForItsTypeAndRecordsTheStaffMember() {
        harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", " staff-1 ", BAN, "Reason", null, null, List.of("note"), null, null, null, false));

        verify(harness.issuerAuthorizer).requirePermission(eq(server),
            argThat(issuer -> "staff-1".equals(issuer.staffId())), eq(PermissionService.punishmentApplyPermissionId(BAN)));
        assertThat(harness.inserted().getIssuerId()).isEqualTo("staff-1");
    }

    @Test
    void aPluginPunishmentRefusedByTheAuthorizerWritesNothing() {
        doThrow(new ForbiddenException("You do not have permission to do this"))
            .when(harness.issuerAuthorizer).requirePermission(any(), any(), anyString());

        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", "staff-1", BAN, "Reason", null, null, null, null, null, null, false)))
            .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(harness.punishments);
    }

    @Test
    void aPluginPunishmentWaitsForItsAcknowledgement() {
        harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, BAN, "Reason", null, null, null, null, null, null, true));

        assertThat(harness.inserted().data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
        assertThat(harness.inserted().getStarted()).isNull();
        assertThat(harness.inserted().data().asMap()).doesNotContainKey("pendingAcknowledgement");
    }

    @Test
    void creationClosesTicketsInOneUnitAndPublishesAfterIt() {
        doAnswer(call -> {
            assertThat(harness.unitOfWork.insideWrite()).isTrue();
            return null;
        }).when(harness.tickets).closeTicketForPunishment(any(), anyString(), anyString(), any());
        doAnswer(call -> {
            assertThat(harness.unitOfWork.insideWrite()).isFalse();
            return null;
        }).when(harness.realtime).punishmentIssued(any(), any());

        harness.issueFromPanel(server, MOD, new CreatePunishmentRequest(
            "Mod", null, PunishmentIssuerKind.STAFF, BAN, null, null, List.of("T-2", "T-1"), null, null, null, "Cheating", null));

        assertThat(harness.unitOfWork.writes()).isEqualTo(1);
        verify(harness.tickets).closeTicketForPunishment(server, "T-1", PLAYER_UUID.toString(), new TicketAuthor("Mod", null));
        verify(harness.tickets).closeTicketForPunishment(server, "T-2", PLAYER_UUID.toString(), new TicketAuthor("Mod", null));
        verify(harness.realtime).punishmentIssued(eq(server), any());
        verify(harness.webhooks).publish(eq(WebhookEvent.NEW_PUNISHMENTS), any());
    }

    @Test
    void aFailedTicketCloseFailsTheCreationAndPublishesNothing() {
        doThrow(new IllegalStateException("write failed"))
            .when(harness.tickets).closeTicketForPunishment(any(), anyString(), anyString(), any());

        assertThatThrownBy(() -> harness.issueFromPanel(server, MOD, new CreatePunishmentRequest(
            "Mod", null, PunishmentIssuerKind.STAFF, BAN, null, null, List.of("T-1"), null, null, null, "Cheating", null)))
            .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(harness.realtime, harness.webhooks);
        assertThat(harness.unitOfWork.writes()).isZero();
    }

    @Test
    void aPanelPunishmentClosesItsReportWithTheDraftedReplyInTheSameUnit() {
        doAnswer(call -> {
            assertThat(harness.unitOfWork.insideWrite()).isTrue();
            return null;
        }).when(harness.tickets).closeReportWithReply(any(), anyString(), anyString(), any());
        AddReplyRequest accepted = new AddReplyRequest(new TicketAuthor("SessionStaff", null), "We accepted your report.", null, "Accept", null);

        harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, ACTING_EMAIL, SESSION_ISSUER, attaching(List.of("T-2", "T-1")),
            new ReportReplyRequest("T-2", accepted));

        assertThat(harness.unitOfWork.writes()).isEqualTo(1);
        verify(harness.tickets).closeReportWithReply(server, "T-2", PLAYER_UUID.toString(), accepted);
        verify(harness.tickets).closeTicketForPunishment(eq(server), eq("T-1"), eq(PLAYER_UUID.toString()), any());
        verify(harness.tickets, never()).closeTicketForPunishment(any(), eq("T-2"), anyString(), any());
    }

    @Test
    void aReportReplyThatCannotBeSentFailsThePunishment() {
        doThrow(new IllegalStateException("report already closed"))
            .when(harness.tickets).closeReportWithReply(any(), anyString(), anyString(), any());

        assertThatThrownBy(() -> harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, ACTING_EMAIL, SESSION_ISSUER,
            attaching(List.of("T-1")), new ReportReplyRequest("T-1", APPEAL_REPLY)))
            .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(harness.realtime, harness.webhooks);
        assertThat(harness.unitOfWork.writes()).isZero();
    }

    @Test
    void aReportReplyForATicketThePunishmentDoesNotLinkIsRefusedBeforeAnyWrite() {
        assertThatThrownBy(() -> harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, ACTING_EMAIL, SESSION_ISSUER,
            attaching(List.of("T-1")), new ReportReplyRequest("T-9", APPEAL_REPLY)))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, ACTING_EMAIL, SESSION_ISSUER,
            request(BAN, null, null, null), new ReportReplyRequest("T-1", APPEAL_REPLY)))
            .isInstanceOf(ValidationException.class);

        verifyNoInteractions(harness.punishments, harness.tickets);
    }

    @Test
    void evidenceStoredOnThisServerIsMarkedAttached() {
        String url = "/storage/evidence/proof.png";
        when(harness.urls.keyOf(url)).thenReturn(Optional.of("evidence/proof.png"));
        when(harness.storageFiles.markAttached(List.of("evidence/proof.png"))).thenReturn(1);

        harness.issueFromPanel(server, MOD, new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, null,
            List.of(new CreateEvidenceRequest("proof.png", "file", url, "proof.png", "image/png", 12L)),
            null, null, null, null, "Cheating", null));

        verify(harness.storageFiles).markAttached(List.of("evidence/proof.png"));
    }

    @Test
    void evidenceWithAnUnsafeUrlIsRefusedBeforeAnyWrite() {
        assertInvalid(new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, null,
            List.of(new CreateEvidenceRequest("proof.png", "file", "javascript:alert(1)", "proof.png", "image/png", 12L)),
            null, null, null, null, "Cheating", null));

        verifyNoInteractions(harness.punishments, harness.storageFiles);
    }

    @Test
    void theCascadePardonsOnlyLinkedBansInForceAndSaysWhy() {
        Punishment active = draft("LINKED01", Punishment.LINKED_BAN_TYPE_ORDINAL, null, NOW, null);
        Punishment ended = draft("LINKED02", Punishment.LINKED_BAN_TYPE_ORDINAL, 1L, NOW.minusSeconds(60), null);
        Punishment otherType = draft("OTHER001", BAN, null, NOW, null);
        when(harness.punishments.findLinkedBans("PARENTID"))
            .thenReturn(List.of(harness.store(active), harness.store(ended), harness.store(otherType)));

        harness.linkedBans.pardon(server, "PARENTID", ParentEnding.ROLLED_BACK);

        String reason = ParentEnding.ROLLED_BACK.reason();
        verify(harness.punishments).appendModification(eq("LINKED01"), eq(4),
            argThat(modification -> modification.type().equals("SYSTEM_PARDON") && modification.reason().equals(reason)),
            eq(PunishmentPatch.builder().status(PunishmentStatus.PARDONED).build()),
            argThat(notes -> notes.getFirst().text().equals(reason)));
        verify(harness.punishments, never()).appendModification(eq("LINKED02"), anyInt(), any(), any(), any());
        verify(harness.punishments, never()).appendModification(eq("OTHER001"), anyInt(), any(), any(), any());
        verify(harness.realtime).punishmentsPardoned(eq(server), argThat(changed -> changed.size() == 1));
    }

    @Test
    void pardoningARolledBackPunishmentIsANoOp() {
        Punishment rolledBack = draft("PUNISH01", BAN, null, NOW, null);
        rolledBack.getModifications().add(change("M1", "ROLLBACK", NOW, null));
        harness.store(rolledBack);

        PunishmentOperationResult result = harness.lifecycle.pardonPunishment(server, "PUNISH01", "Mod", null, null, null);

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(result.message()).isEqualTo("Punishment has already been rolled back");
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANUAL_PARDON", "APPEAL_ACCEPT"})
    void aPanelPardonOfAnEndedPunishmentAddsNoModification(PunishmentModificationType type) {
        Punishment rolledBack = draft("PUNISH01", BAN, null, NOW, null);
        rolledBack.data().setAltBlocking(true);
        rolledBack.getModifications().add(change("M1", "ROLLBACK", NOW, null));
        PunishmentRecord stored = harness.store(rolledBack);

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(type, "Mod", null, null, "Reviewed", "APPEAL-1"), Shortenings.PERMITTED);

        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verify(harness.punishments, never()).findLinkedBans(anyString());
        if (type == PunishmentModificationType.APPEAL_ACCEPT) {
            verify(harness.realtime).punishmentDetailsChanged(server, stored);
            verify(harness.appeals).applyOutcomeForPunishment(eq(server), eq("APPEAL-1"), eq("PUNISH01"), any(), eq(new TicketAuthor("Mod", null)), isNull());
        }
        verifyNoMoreInteractions(harness.realtime);
    }

    @Test
    void anAppealDecisionOnAnEndedPunishmentStillCarriesTheReply() {
        Punishment pardoned = draft("PUNISH01", BAN, null, NOW, null);
        pardoned.getModifications().add(change("M1", "MANUAL_PARDON", NOW, null));
        harness.store(pardoned);

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01", new AddModificationRequest(
            PunishmentModificationType.APPEAL_ACCEPT, "Mod", null, null, "", "APPEAL-1", APPEAL_REPLY), Shortenings.PERMITTED);

        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verify(harness.appeals).applyOutcomeForPunishment(eq(server), eq("APPEAL-1"), eq("PUNISH01"), any(), eq(new TicketAuthor("Mod", null)),
            eq(APPEAL_REPLY));
    }

    @Test
    void anAppealDecisionHandsItsReplyToTheAppealInTheSameUnit() {
        harness.store(draft("PUNISH01", BAN, null, NOW, null));

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01", new AddModificationRequest(
            PunishmentModificationType.APPEAL_REJECT, "Mod", null, null, "", "APPEAL-1", APPEAL_REPLY), Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), anyInt(),
            argThat(modification -> modification.type().equals("APPEAL_REJECT")), any(), any());
        verify(harness.appeals, times(1)).applyOutcomeForPunishment(eq(server), eq("APPEAL-1"), eq("PUNISH01"), any(),
            eq(new TicketAuthor("Mod", null)), eq(APPEAL_REPLY));
    }

    @ParameterizedTest
    @CsvSource({
        "APPEAL_ACCEPT, NULL",
        "MANUAL_PARDON, APPEAL-1"
    })
    void aReplyWithoutAnAppealDecisionIsRefusedBeforeAnyWrite(PunishmentModificationType type, String appealTicketId) {
        harness.store(draft("PUNISH01", BAN, null, NOW, null));

        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01", new AddModificationRequest(
            type, "Mod", null, null, "", "NULL".equals(appealTicketId) ? null : appealTicketId, APPEAL_REPLY),
            Shortenings.PERMITTED))
            .isInstanceOf(ValidationException.class);
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verifyNoInteractions(harness.appeals);
    }

    @Test
    void aPardonOfABanWithoutAltBlockingEndsTheLinkedBanThatStaffIssued() {
        harness.store(draft("PUNISH01", BAN, null, NOW, null));
        PunishmentRecord linkedBan = harness.store(draft("LINKED01", Punishment.LINKED_BAN_TYPE_ORDINAL, null, NOW, null));
        when(harness.punishments.findLinkedBans("PUNISH01")).thenReturn(List.of(linkedBan));

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.MANUAL_PARDON, "Mod", null, null, "Reviewed", null),
            Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4), any(),
            eq(PunishmentPatch.builder().status(PunishmentStatus.PARDONED).build()), eq(List.of()));
        verify(harness.punishments).appendModification(eq("LINKED01"), eq(4),
            argThat(modification -> modification.reason().equals(ParentEnding.PARDONED.reason())), any(), any());
    }

    @Test
    void aClientCannotForgeARollbackAsAModification() {
        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.ROLLBACK, "Mod", null, null, null, null), Shortenings.PERMITTED))
            .isInstanceOf(ValidationException.class);
        verifyNoInteractions(harness.punishments);
    }

    @ParameterizedTest
    @CsvSource({
        "SET_ALT_BLOCKING_TRUE, true, NULL",
        "SET_ALT_BLOCKING_FALSE, false, NULL",
        "SET_WIPING_TRUE, NULL, true",
        "SET_WIPING_FALSE, NULL, false"
    })
    void aPanelOptionChangeChangesTheFlagAndNeitherTheTimerNorTheQueue(PunishmentModificationType type, String altBlocking, String wiping) {
        harness.store(draft("PUNISH01", BAN, HOUR, null, null));
        PunishmentPatch expected = PunishmentPatch.builder()
            .altBlocking("NULL".equals(altBlocking) ? null : Boolean.valueOf(altBlocking))
            .wipeAfterExpiry("NULL".equals(wiping) ? null : Boolean.valueOf(wiping))
            .build();

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(type, "Mod", null, HOUR, "Reviewed", null), Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4),
            argThat(modification -> modification.type().equals(type.name()) && modification.effectiveDuration() == null),
            eq(expected), any());
        verify(harness.punishments, never()).markStarted(anyString(), any());
        verify(harness.realtime).punishmentModified(eq(server), any());
    }

    @ParameterizedTest
    @CsvSource({
        "ALT_BLOCKING, true, SET_ALT_BLOCKING_TRUE",
        "ALT_BLOCKING, false, SET_ALT_BLOCKING_FALSE",
        "STAT_WIPE, true, SET_WIPING_TRUE",
        "STAT_WIPE, false, SET_WIPING_FALSE"
    })
    void aPluginToggleRecordsTheSameModificationAsThePanel(String option, boolean enabled, String type) {
        harness.store(draft("PUNISH01", BAN, HOUR, NOW, null));

        harness.mutations.toggleOption(server, "PUNISH01", option, enabled, "Mod", null, Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4),
            argThat(modification -> modification.type().equals(type) && "Mod".equals(modification.issuerName())
                && modification.effectiveDuration() == null),
            any(), eq(List.of()));
        verify(harness.punishments, never()).appendNote(anyString(), any());
        verify(harness.realtime).punishmentModified(eq(server), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET_ALT_BLOCKING_TRUE", "SET_WIPING_TRUE"})
    void thePanelCannotSwitchOnAnOptionTheTypeDoesNotOffer(PunishmentModificationType type) {
        harness.store(draft("PUNISH01", CONFIGURED, HOUR, NOW, null));

        assertThatThrownBy(() -> harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(type, "Mod", null, null, "Reviewed", null), Shortenings.PERMITTED))
            .isInstanceOf(ValidationException.class);
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET_ALT_BLOCKING_FALSE", "SET_WIPING_FALSE"})
    void anOptionCanAlwaysBeSwitchedOff(PunishmentModificationType type) {
        harness.store(draft("PUNISH01", CONFIGURED, HOUR, NOW, null));

        harness.mutations.addModification(server, PLAYER_UUID, "PUNISH01",
            new AddModificationRequest(type, "Mod", null, null, "Reviewed", null), Shortenings.PERMITTED);

        verify(harness.punishments).appendModification(eq("PUNISH01"), eq(4), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET_ALT_BLOCKING_TRUE", "SET_WIPING_TRUE"})
    void anOptionOfAnotherPlayersPunishmentCannotBeChanged(PunishmentModificationType type) {
        harness.store(draft("PUNISH01", BAN, null, NOW, null));

        assertThatThrownBy(() -> harness.mutations.addModification(server, UUID.randomUUID(), "PUNISH01",
            new AddModificationRequest(type, "Mod", null, null, "Reviewed", null), Shortenings.PERMITTED))
            .isInstanceOf(ResourceNotFoundException.class);
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
    }

    @Test
    void aPunishmentOfAnotherPlayerCannotBeModifiedThroughThisPlayersPath() {
        harness.store(draft("PUNISH01", BAN, null, NOW, null));
        UUID someoneElse = UUID.randomUUID();

        assertThatThrownBy(() -> harness.mutations.addModification(server, someoneElse, "PUNISH01",
            new AddModificationRequest(PunishmentModificationType.MANUAL_PARDON, "Mod", null, null, null, null), Shortenings.PERMITTED))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> harness.mutations.modifyPunishmentTickets(server, someoneElse, "PUNISH01",
            new ModifyPunishmentTicketsRequest(List.of("T-1"), null, true, "Mod", null), "mod@example.com"))
            .isInstanceOf(ResourceNotFoundException.class);
        verify(harness.punishments, never()).appendModification(anyString(), anyInt(), any(), any(), any());
        verifyNoInteractions(harness.tickets);
    }

    @Test
    void ticketChangesCloseAddedAndReopenRemovedTickets() {
        Punishment punishment = draft("PUNISH01", BAN, null, NOW, null);
        punishment.getAttachedTicketIds().addAll(List.of("T-1", "T-2"));
        harness.store(punishment);

        harness.mutations.modifyPunishmentTickets(server, "PUNISH01",
            new ModifyPunishmentTicketsRequest(List.of("T-3"), List.of("T-1"), true, "Mod", null));

        verify(harness.punishments).patch("PUNISH01", 4, PunishmentPatch.NONE);
        verify(harness.punishments).replaceTickets("PUNISH01", List.of("T-2", "T-3"));
        verify(harness.tickets).closeTicketForPunishment(server, "T-3", PLAYER_UUID.toString(), new TicketAuthor("Mod", null));
        verify(harness.tickets).reopenTicketForPunishment(server, "T-1", PLAYER_UUID.toString(), new TicketAuthor("Mod", null));
        verify(harness.tickets, never()).closeTicketForPunishment(server, "T-2", PLAYER_UUID.toString(), new TicketAuthor("Mod", null));
    }

    @Test
    void closingOrReopeningLinkedReportsFromThePanelNeedsTheTicketClosePermission() {
        Punishment punishment = draft("PUNISH01", BAN, null, NOW, null);
        punishment.getAttachedTicketIds().add("T-1");
        harness.store(punishment);
        doThrow(new ForbiddenException("You do not have permission to make this change to a ticket"))
            .when(harness.ticketChanges).requirePermitted(server, "mod@example.com", EnumSet.of(TicketChange.STATUS));

        assertThatThrownBy(() -> harness.mutations.modifyPunishmentTickets(server, PLAYER_UUID, "PUNISH01",
            new ModifyPunishmentTicketsRequest(List.of("T-2"), List.of("T-1"), true, "Mod", null), "mod@example.com"))
            .isInstanceOf(ForbiddenException.class);
        verify(harness.punishments, never()).replaceTickets(anyString(), any());
        verifyNoInteractions(harness.tickets);

        harness.mutations.modifyPunishmentTickets(server, PLAYER_UUID, "PUNISH01",
            new ModifyPunishmentTicketsRequest(List.of("T-2"), List.of("T-1"), false, "Mod", null), "mod@example.com");

        verify(harness.punishments).replaceTickets("PUNISH01", List.of("T-2"));
        verifyNoInteractions(harness.tickets);
    }

    @Test
    void linkingTicketsWhenIssuingInGameNeedsTheTicketLinkPermission() {
        doThrow(new ForbiddenException("You do not have permission to do this"))
            .when(harness.issuerAuthorizer).requirePermission(any(), any(), eq(PermissionService.PUNISHMENT_MODIFY_TICKETS));

        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", "staff-1", BAN, "Reason", null, null, null, List.of("T-1"), null, null, false)))
            .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(harness.punishments, harness.tickets);

        harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", "staff-1", BAN, "Reason", null, null, null, null, null, null, false));

        verify(harness.issuerAuthorizer, times(1))
            .requirePermission(any(), any(), eq(PermissionService.PUNISHMENT_MODIFY_TICKETS));
        verifyNoInteractions(harness.tickets);
    }

    @Test
    void attachingAReportWhenIssuingInGameNeedsThePermissionToCloseTickets() {
        doThrow(new ForbiddenException("You do not have permission to do this"))
            .when(harness.issuerAuthorizer).requirePermission(any(), any(), eq(PermissionService.TICKET_CLOSE_ALL));

        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", "staff-1", BAN, "Reason", null, null, null, List.of("T-1"), null, null, false)))
            .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(harness.punishments, harness.tickets);
    }

    @Test
    void aKickOfAPlayerWhoIsNotOnlineIsRefusedAndStoresNothing() {
        harness.player.data().setOnline(false);

        assertThatThrownBy(() -> harness.lifecycle.createMinecraftPunishment(server, new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, KICK, "Reason", null, null, null, null, null, null, true)))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentLifecycleService.TARGET_OFFLINE));
        verify(harness.punishments, never()).insertIfAbsent(anyString(), any(), any());
        verifyNoInteractions(harness.webhooks);
    }

    @Test
    void theNewPunishmentWebhookLeavesTheDurationOfAKickEmpty() {
        harness.player.data().setOnline(true);
        harness.issueFromPanel(server, MOD, request(KICK, null, null, null));

        assertThat(newPunishmentWebhook()).containsEntry("duration", "");
    }

    @Test
    void theNewPunishmentWebhookFormatsTheDurationOfATimedBan() {
        harness.issueFromPanel(server, MOD, request(BAN, null, null, HOUR));

        assertThat(newPunishmentWebhook()).containsEntry("duration", PunishmentMapper.formatDuration(HOUR, false));
    }

    @Test
    void theNewPunishmentWebhookCallsABanWithoutADurationPermanent() {
        harness.issueFromPanel(server, MOD, request(BAN, null, null, null));

        assertThat(newPunishmentWebhook()).containsEntry("duration", "Permanent");
    }

    @Test
    void theNewPunishmentWebhookReportsTheReasonAndSeverityGivenOnlyInData() {
        harness.issueFromPanel(server, MOD, new CreatePunishmentRequest(
            "Mod", null, PunishmentIssuerKind.STAFF, BAN, null, null, null, null, null,
            Map.of("reason", "Spoken in data", "severity", "severe"), null, null));

        assertThat(newPunishmentWebhook())
            .containsEntry("reason", "Spoken in data")
            .containsEntry("severity", "severe");
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> newPunishmentWebhook() {
        ArgumentCaptor<Map<String, String>> variables = ArgumentCaptor.forClass(Map.class);
        verify(harness.webhooks).publish(eq(WebhookEvent.NEW_PUNISHMENTS), variables.capture());
        return variables.getValue();
    }

    private void assertInvalid(CreatePunishmentRequest request) {
        assertThatThrownBy(() -> harness.issueFromPanel(server, MOD, request))
            .isInstanceOf(ValidationException.class);
    }

    private static Punishment banned(String id) {
        Punishment banned = draft(id, BAN, null, NOW, null);
        banned.data().setEnforcementCategory(ResolvedCategory.BAN);
        return banned;
    }

    private static CreatePunishmentRequest request(int ordinal, String severity, Map<String, Object> data, Long duration) {
        return new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, ordinal, null, null, null, severity, null, data, "Rule broken", duration);
    }

    private static MinecraftCreatePunishmentRequest fromGame(Map<String, Object> data) {
        return new MinecraftCreatePunishmentRequest(
            PLAYER_UUID.toString(), "Mod", null, BAN, "Cheating", null, data, null, null, null, null, true);
    }

    private static CreatePunishmentRequest attaching(List<String> ticketIds) {
        return new CreatePunishmentRequest(null, null, PunishmentIssuerKind.UNKNOWN, BAN, null, null, ticketIds,
            null, null, null, "Cheating", null);
    }
}
