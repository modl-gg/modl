package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceLabelVerdict;
import gg.modl.backend.voice.repository.VoiceClipLabelRepository;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceClipLabelServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String STAFF = "mod@example.com";
    private static final String ROLE = "moderator";
    private static final String REVISION = "a".repeat(64);
    private static final List<VoiceClipLabelService.LabelInput> ABUSIVE =
        List.of(new VoiceClipLabelService.LabelInput(0, VoiceLabelVerdict.ABUSIVE, "slur"));

    private final Server server = TestServers.server("server", "owner@example.com");
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final VoiceClipLabelRepository labels = mock(VoiceClipLabelRepository.class);
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private VoiceClipLabelService service;

    @BeforeEach
    void setUp() {
        AuditActors actors = mock(AuditActors.class);
        when(actors.account(server, STAFF)).thenReturn(AuditActor.named("Mod"));
        when(roles.panelPerformer(server, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, ROLE, false, true));
        when(clips.lockById("clip")).thenReturn(Optional.of(clip(REVISION)));
        service = new VoiceClipLabelService(clips, labels, actors, auditor, roles, permissions, new ImmediateUnitOfWork(),
            new MutableClock(NOW));
    }

    @Test
    void staffWhoMayModifyPunishmentsLabelATrackAndTheLabelIsAudited() {
        when(permissions.hasPermission(server, ROLE, PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);

        service.submit(server, STAFF, "clip", REVISION, ABUSIVE);

        verify(labels).save(new VoiceClipLabel("clip", 0, VoiceLabelVerdict.ABUSIVE, "slur", "Mod", NOW));
        verify(auditor).recordModerationAction(eq(server), eq(STAFF), anyString());
    }

    @Test
    void aSubmissionWhoseAuditEntryFailsIsRefused() {
        when(permissions.hasPermission(server, ROLE, PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);
        doThrow(new IllegalStateException("audit down")).when(auditor).recordModerationAction(any(), any(), anyString());

        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION, ABUSIVE)).hasMessage("audit down");
    }

    @Test
    void labelsForARevisionThatWasRewrittenMeanwhileAreRefusedAndNothingIsStored() {
        when(permissions.hasPermission(server, ROLE, PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);
        when(clips.findById("clip")).thenReturn(Optional.of(clip(REVISION)));
        when(clips.lockById("clip")).thenReturn(Optional.of(clip("b".repeat(64))));

        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION, ABUSIVE))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_CHANGED);

        verify(labels, never()).save(any());
        verify(auditor, never()).recordModerationAction(any(), any(), anyString());
    }

    @Test
    void staffWithoutPunishmentModifyCannotLabel() {
        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION, ABUSIVE)).isInstanceOf(ForbiddenException.class);

        verify(labels, never()).save(any());
        verify(auditor, never()).recordModerationAction(any(), any(), anyString());
    }

    @Test
    void anUnknownSessionCannotLabel() {
        when(roles.panelPerformer(server, null)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        assertThatThrownBy(() -> service.submit(server, null, "clip", REVISION, ABUSIVE)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void anEmptySubmissionOrAMissingTrackIsRefusedAndNothingIsAudited() {
        when(permissions.hasPermission(server, ROLE, PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);

        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION, List.of()))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_LABEL_INVALID);
        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION,
            List.of(new VoiceClipLabelService.LabelInput(2, VoiceLabelVerdict.CLEAN, ""))))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_LABEL_INVALID);

        verify(labels, never()).save(any());
        verify(auditor, never()).recordModerationAction(any(), any(), anyString());
    }

    @Test
    void notesAreMeasuredInCharacters() {
        when(permissions.hasPermission(server, ROLE, PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);
        String longest = "\uD83D\uDE00".repeat(VoiceClipLabel.MAX_NOTES);

        service.submit(server, STAFF, "clip", REVISION, List.of(new VoiceClipLabelService.LabelInput(0, VoiceLabelVerdict.CLEAN, longest)));

        verify(labels).save(new VoiceClipLabel("clip", 0, VoiceLabelVerdict.CLEAN, longest, "Mod", NOW));
        assertThatThrownBy(() -> service.submit(server, STAFF, "clip", REVISION,
            List.of(new VoiceClipLabelService.LabelInput(0, VoiceLabelVerdict.CLEAN, longest + "a"))))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_LABEL_INVALID);
    }

    private static VoiceClip clip(String revision) {
        return VoiceClip.builder().id("clip").targetUuid(VoiceTestClips.TARGET).status(MediaStatus.COMPLETE).trackCount(2)
            .sha256(revision).createdAt(NOW).build();
    }
}
