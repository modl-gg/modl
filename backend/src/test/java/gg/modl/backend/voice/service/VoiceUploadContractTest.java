package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.upload.MediaConfirmation;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.service.AttachableReplays;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import gg.modl.backend.ticket.repository.JooqTicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import gg.modl.backend.ticket.service.TicketEvidenceService.MediaRef;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.controller.MinecraftVoiceClipController;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.repository.JooqVoiceExemptionRepository;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;

class VoiceUploadContractTest {
    private static final MinecraftCredential PROXY = new MinecraftCredential(ServerKeyScope.FULL, "key-proxy", "proxy");
    private static final MinecraftCredential OTHER_PROXY = new MinecraftCredential(ServerKeyScope.FULL, "key-other", "other");
    private static final MinecraftCredential MEMBER = new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-lobby", "lobby");

    private static final Server SERVER = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aValidClipIsUploadedConfirmedAndRecordedWithItsSpeakers(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());

            assertThat(fixture.confirm(clipId, PROXY)).isEqualTo(MediaConfirmation.CONFIRMED);

            VoiceClip stored = fixture.clips.findById(clipId).orElseThrow();
            assertThat(stored.status()).isEqualTo(MediaStatus.COMPLETE);
            assertThat(stored.targetName()).isEqualTo("Target");
            assertThat(stored.trackCount()).isEqualTo(2);
            assertThat(fixture.clips.speakers(clipId)).extracting(VoiceClipSpeaker::speakerUuid)
                .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.REPORTER);
            assertThat(fixture.confirm(clipId, PROXY)).isEqualTo(MediaConfirmation.CONFIRMED);
        }
    }

    @SqlContractTest
    void aZipThatOnlyLooksLikeAClipFailsIsDiscardedAndAnswersFileInvalid(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, deflatedLookalike());
            String storageKey = fixture.clips.findById(clipId).orElseThrow().storageKey();

            assertThatThrownBy(() -> fixture.controller.confirm(clipId, fixture.request(PROXY)))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_FILE_INVALID);

            assertThat(fixture.clips.findById(clipId).orElseThrow().status()).isEqualTo(MediaStatus.FAILED);
            assertThat(fixture.clips.speakers(clipId)).isEmpty();
            verify(fixture.deletions).discard(SERVER, storageKey);
            assertThat(fixture.confirm(clipId, PROXY)).isEqualTo(MediaConfirmation.ALREADY_FAILED);
        }
    }

    @SqlContractTest
    void onlyTheKeyThatUploadedAClipCanConfirmIt(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());
            String instanceClip = fixture.uploaded(MinecraftCredential.instanceKey(), VoiceTestClips.twoSpeakers());

            assertThatThrownBy(() -> fixture.controller.confirm(clipId, fixture.request(OTHER_PROXY)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_NOT_FOUND);
            assertThat(fixture.clips.findById(clipId).orElseThrow().status()).isEqualTo(MediaStatus.PENDING);

            assertThat(fixture.confirm(instanceClip, OTHER_PROXY)).isEqualTo(MediaConfirmation.CONFIRMED);
        }
    }

    @SqlContractTest
    void aConfirmWithoutAFreeValidationSlotAsksToRetry(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());
            Optional<MediaValidationGate.Permit> first = fixture.gate.tryEnter();
            Optional<MediaValidationGate.Permit> second = fixture.gate.tryEnter();
            assertThat(first).isPresent();
            assertThat(second).isPresent();

            assertThatThrownBy(() -> fixture.controller.confirm(clipId, fixture.request(PROXY)))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_VALIDATION_UNAVAILABLE);

            first.get().close();
            second.get().close();
            assertThat(fixture.confirm(clipId, PROXY)).isEqualTo(MediaConfirmation.CONFIRMED);
        }
    }

    @SqlContractTest
    void aMemberWithoutACaptureGrantIsRefusedBeforeAnythingIsStored(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            assertThatThrownBy(() -> fixture.uploads.initUpload(SERVER, MEMBER, upload("request-1", 1_000)))
                .isInstanceOf(ForbiddenException.class)
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CAPTURE_REQUEST_INVALID);

            assertThat(fixture.clips.findIdsInvolving(VoiceTestClips.TARGET, null, 10)).isEmpty();
            verify(fixture.limits, never()).reserve(anyString(), anyLong(), any());
        }
    }

    @SqlContractTest
    void anExemptSpeakerIsRemovedBeforeTheClipIsRecordedAndAnExemptTargetIsRefused(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());
            String uploadKey = fixture.clips.findById(clipId).orElseThrow().storageKey();
            fixture.exempt(VoiceTestClips.REPORTER);

            assertThat(fixture.confirm(clipId, PROXY)).isEqualTo(MediaConfirmation.CONFIRMED);

            VoiceClip stored = fixture.clips.findById(clipId).orElseThrow();
            assertThat(stored.status()).isEqualTo(MediaStatus.COMPLETE);
            assertThat(stored.storageKey()).isNotEqualTo(uploadKey).startsWith(StorageKeyUtils.parentPrefix(uploadKey));
            assertThat(stored.fileSize()).isEqualTo(fixture.read(stored).length);
            verify(fixture.limits).reserveReplacement(uploadKey, stored.storageKey(), stored.fileSize());
            verify(fixture.deletions).discard(SERVER, uploadKey);
            assertThat(stored.trackCount()).isEqualTo(1);
            assertThat(fixture.clips.speakers(clipId)).extracting(VoiceClipSpeaker::speakerUuid).containsExactly(VoiceTestClips.TARGET);
            assertThat(VoiceArchives.scan(fixture.read(stored)).manifest().getTracksCount()).isEqualTo(1);

            fixture.exempt(VoiceTestClips.TARGET);
            assertThatThrownBy(() -> fixture.uploads.initUpload(SERVER, PROXY, upload(null, 1_000)))
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_TARGET_EXEMPT);
        }
    }

    @SqlContractTest
    void aTargetExemptedAfterTheUploadStartedIsRefusedAsExemptAndDiscarded(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String clipId = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());
            String storageKey = fixture.clips.findById(clipId).orElseThrow().storageKey();
            fixture.exempt(VoiceTestClips.TARGET);

            assertThatThrownBy(() -> fixture.controller.confirm(clipId, fixture.request(PROXY)))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_TARGET_EXEMPT);

            assertThat(fixture.clips.findById(clipId).orElseThrow().status()).isEqualTo(MediaStatus.FAILED);
            verify(fixture.deletions).discard(SERVER, storageKey);
        }
    }

    @SqlContractTest
    void aMemberAttachesAReplayOfTheReportedPlayerOnlyToAnOpenTicketItFiled(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String replayId = fixture.completedReplay(VoiceTestClips.TARGET);
            TicketEvidenceService evidence = fixture.evidence();
            MinecraftTicketService tickets = fixture.tickets.minecraftService(evidence);
            List<MediaRef> replay = List.of(new MediaRef(MediaKind.REPLAY, replayId));

            Ticket filed = tickets.createMinecraftTicket(SERVER, report(null, MEMBER.keyName()));
            Ticket byAnotherServer = tickets.createMinecraftTicket(SERVER, report(null, "survival"));
            Ticket unnamed = tickets.createMinecraftTicket(SERVER, report(null, null));
            Ticket byAPlayer = tickets.createMinecraftTicket(SERVER, report(VoiceTestClips.REPORTER, MEMBER.keyName()));

            assertThat(evidence.attach(filed.getId(), replay, Optional.of(MEMBER))).isEqualTo(replay);
            assertThat(evidence.attach(byAnotherServer.getId(), replay, Optional.of(MEMBER))).isEmpty();
            assertThat(evidence.attach(unnamed.getId(), replay, Optional.of(MEMBER))).isEmpty();
            assertThat(evidence.attach(byAPlayer.getId(), replay, Optional.of(MEMBER))).isEmpty();
            assertThat(evidence.attach(byAnotherServer.getId(), replay, Optional.empty())).isEqualTo(replay);
        }
    }

    @SqlContractTest
    void aMemberAttachesNothingToAClosedOrLockedTicketWhileAFullKeyStillCan(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String replayId = fixture.completedReplay(VoiceTestClips.TARGET);
            TicketEvidenceService evidence = fixture.evidence();
            MinecraftTicketService tickets = fixture.tickets.minecraftService(evidence);
            List<MediaRef> replay = List.of(new MediaRef(MediaKind.REPLAY, replayId));
            Ticket closed = tickets.createMinecraftTicket(SERVER, report(null, MEMBER.keyName()));
            Ticket locked = tickets.createMinecraftTicket(SERVER, report(null, MEMBER.keyName()));
            fixture.change(closed, TicketStatus.CLOSED, false);
            fixture.change(locked, TicketStatus.OPEN, true);

            assertThat(evidence.attach(closed.getId(), replay, Optional.of(MEMBER))).isEmpty();
            assertThat(evidence.attach(locked.getId(), replay, Optional.of(MEMBER))).isEmpty();
            assertThat(fixture.attached(closed)).isEmpty();
            assertThat(evidence.attach(closed.getId(), replay, Optional.empty())).isEqualTo(replay);
            assertThat(fixture.attached(closed)).extracting(TicketMedia::mediaId).containsExactly(replayId);
        }
    }

    @SqlContractTest
    void evidenceAttachesOnlyClipsOfTheReportedPlayerThatTheMemberUploaded(DialectTarget target) throws IOException {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            String proxyClip = fixture.uploaded(PROXY, VoiceTestClips.twoSpeakers());
            String otherTarget = fixture.uploaded(PROXY, VoiceTestClips.ofTarget(VoiceTestClips.BYSTANDER),
                VoiceTestClips.BYSTANDER);
            TicketEvidenceService evidence = fixture.evidence();
            Ticket report = fixture.tickets.minecraftService(evidence).createMinecraftTicket(SERVER, report(null, null));

            assertThat(evidence.attach(report.getId(), List.of(new MediaRef(MediaKind.VOICE, proxyClip),
                new MediaRef(MediaKind.VOICE, otherTarget)), Optional.empty()))
                .containsExactly(new MediaRef(MediaKind.VOICE, proxyClip));
            assertThat(evidence.attach(report.getId(), List.of(new MediaRef(MediaKind.VOICE, proxyClip)), Optional.of(MEMBER)))
                .isEmpty();

            Ticket created = fixture.tickets.minecraftService(evidence).createMinecraftTicket(SERVER, report(null, MEMBER.keyName()),
                List.of(proxyClip), Optional.of(MEMBER));
            assertThat(fixture.attached(created)).isEmpty();
        }
    }

    private static VoiceClipUpload upload(@Nullable String captureRequestId, long size) {
        return upload(captureRequestId, size, VoiceTestClips.TARGET);
    }

    private static VoiceClipUpload upload(@Nullable String captureRequestId, long size, String targetUuid) {
        return new VoiceClipUpload(targetUuid, size, 2_000, 2, "1.21.11", "survival", captureRequestId, VoiceClipReason.REPORT,
            VoicePluginName.SIMPLE_VOICE_CHAT, "2.6.27");
    }

    private static MinecraftCreateTicketRequest report(@Nullable String creatorUuid, @Nullable String createdServer) {
        return new MinecraftCreateTicketRequest(creatorUuid, creatorUuid == null ? null : "Reporter", "player", "Player report",
            "talking over everyone",
            VoiceTestClips.TARGET, "Target", List.of(), List.of(), null, createdServer, null, creatorUuid == null ? "voice" : null);
    }

    private static byte[] deflatedLookalike() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("clip.binpb"));
            zip.write(new byte[] {8, 1});
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("tracks/0.opus"));
            zip.write("OggS".getBytes(StandardCharsets.US_ASCII));
            zip.closeEntry();
        }
        return out.toByteArray();
    }

    private record Fixture(
        TicketHarness tickets,
        JooqVoiceClipRepository clips,
        JooqVoiceExemptionRepository exemptions,
        ObjectStorage storage,
        StorageLimitPolicy limits,
        StorageDeletionService deletions,
        MediaValidationGate gate,
        VoiceClipService uploads,
        VoiceClipConfirmationService confirmations,
        MinecraftVoiceClipController controller
    ) implements AutoCloseable {
        static Fixture start(DialectTarget target, Path dataDirectory) {
            TicketHarness tickets = TicketHarness.start(target, dataDirectory.resolve("database"));
            SqlTestDatabase database = tickets.database();
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqVoiceExemptionRepository exemptionRepository = new JooqVoiceExemptionRepository(database.dsl());
            VoiceExemptionService exemptions = new VoiceExemptionService(exemptionRepository, mock(AuditActors.class),
                mock(PanelActionAuditor.class), database.unitOfWork(), database.clock());
            ObjectStorage storage = new LocalObjectStorage(dataDirectory.resolve("storage"), new UploadSigner(() -> "signing-key"),
                database.clock());
            StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
            when(limits.maxUploadBytes(MediaCategory.VOICE)).thenReturn(8L * 1024 * 1024);
            StorageMetadataService metadata = mock(StorageMetadataService.class);
            when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.RECORDED);
            StorageDeletionService deletions = mock(StorageDeletionService.class);
            VoicePlayerNames names = mock(VoicePlayerNames.class);
            when(names.namesOf(anyCollection())).thenReturn(Map.of(VoiceTestClips.TARGET, "Target"));
            MediaValidationGate gate = new MediaValidationGate();
            CaptureGrants noGrants = mock(CaptureGrants.class);
            when(noGrants.claim(any(), anyString(), anyString(), anyString())).thenReturn(Optional.empty());
            VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
            when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(evidenceOn(), 1L, SqlTestDatabase.START));
            VoiceClipService uploads = new VoiceClipService(clips, noGrants, voiceChat, exemptions, mock(VoiceStoragePressure.class),
                limits, storage, database.unitOfWork(), database.clock());
            when(limits.reserveReplacement(anyString(), anyString(), anyLong())).thenReturn(true);
            VoiceClipConfirmationService confirmations = new VoiceClipConfirmationService(clips, storage, limits, metadata, deletions,
                new VoiceClipFileValidator(names, exemptions, voiceChat), gate, database.unitOfWork(), database.clock());
            return new Fixture(tickets, clips, exemptionRepository, storage, limits, deletions, gate, uploads, confirmations,
                new MinecraftVoiceClipController(uploads, confirmations));
        }

        SqlTestDatabase database() {
            return tickets.database();
        }

        String uploaded(MinecraftCredential credential, byte[] archive) throws IOException {
            return uploaded(credential, archive, VoiceTestClips.TARGET);
        }

        String uploaded(MinecraftCredential credential, byte[] archive, String targetUuid) throws IOException {
            String clipId = uploads.initUpload(SERVER, credential, upload(null, archive.length, targetUuid)).clipId();
            String key = clips.findById(clipId).orElseThrow().storageKey();
            storage.write(key, new ByteArrayInputStream(archive), archive.length, VoiceClipService.CONTENT_TYPE);
            return clipId;
        }

        MediaConfirmation confirm(String clipId, MinecraftCredential credential) {
            return confirmations.confirm(SERVER, clipId, Optional.ofNullable(credential.keyId()));
        }

        MockHttpServletRequest request(MinecraftCredential credential) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setAttribute(RequestAttribute.SERVER, SERVER);
            request.setAttribute(RequestAttribute.MINECRAFT_CREDENTIAL, credential);
            return request;
        }

        void exempt(String playerUuid) {
            database().unitOfWork().write(() -> {
                PlayerRepositories.on(database()).players().recordLogin(new LoginUpdate(playerUuid, "Player" + playerUuid.substring(35),
                    "203.0.113.7", null, "hub", "skin", SqlTestDatabase.START, Presence.OPEN));
                exemptions.setExempt(playerUuid, true, "Owner", SqlTestDatabase.START);
            });
        }

        byte[] read(VoiceClip clip) throws IOException {
            try (InputStream in = storage.read(clip.storageKey())) {
                return in.readAllBytes();
            }
        }

        String completedReplay(String targetUuid) {
            ReplayDocument replay = new ReplayDocument();
            replay.setId("replay-" + targetUuid.substring(30));
            replay.setStatus(ReplayDocument.STATUS_COMPLETE);
            replay.setTargetUuid(targetUuid);
            replay.setCreatedAt(SqlTestDatabase.START);
            replay.setStorageKey("modl_instance/replays/" + replay.getId() + ".modlreplay");
            database().unitOfWork().write(() -> replays().insert(replay));
            return replay.getId();
        }

        void change(Ticket ticket, TicketStatus status, boolean locked) {
            database().unitOfWork().write(() -> tickets.tickets().updateHeader(ticket.getId(),
                tickets.tickets().findById(ticket.getId()).orElseThrow().getVersion(),
                TicketHeaderPatch.builder().updatedAt(SqlTestDatabase.START).status(status).locked(locked).build()));
        }

        List<TicketMedia> attached(Ticket ticket) {
            return new JooqTicketMediaRepository(database().dsl(), database().insertIfAbsent()).listByTicket(ticket.getId());
        }

        private JooqReplayRepository replays() {
            return new JooqReplayRepository(database().dsl(), database().jsonColumns(), database().dialect(), database().childRows());
        }

        TicketEvidenceService evidence() {
            return tickets.evidence(List.of(new AttachableVoiceClips(clips), new AttachableReplays(replays())));
        }

        @Override
        public void close() {
            tickets.close();
        }

        private static VoiceChatSettings evidenceOn() {
            VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
            return new VoiceChatSettings(defaults.voiceMutes(), true, defaults.bufferEveryone(), defaults.windowSeconds(),
                defaults.contextSpeakers(), defaults.maxContextSpeakers(), defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null);
        }
    }
}
