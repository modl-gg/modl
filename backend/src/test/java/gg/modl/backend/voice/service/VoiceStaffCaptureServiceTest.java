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
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceStaffCaptureServiceTest {
    private static final String TARGET = "00000000-0000-0000-0000-000000000001";
    private static final MinecraftIssuer STAFF = MinecraftIssuer.of("staff-1", null);
    private static final MinecraftIssuer CONSOLE = MinecraftIssuer.of(null, true);

    private final Server server = TestServers.server("server", "owner@example.com");
    private final MinecraftIssuerAuthorizer authorizer = mock(MinecraftIssuerAuthorizer.class);
    private final IssuerNameResolver issuerNames = mock(IssuerNameResolver.class);
    private final VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final VoicePlayerNames playerNames = mock(VoicePlayerNames.class);
    private final LogService auditLog = mock(LogService.class);
    private final TicketEvidenceService tickets = mock(TicketEvidenceService.class);
    private final VoiceStaffCaptureService service = new VoiceStaffCaptureService(authorizer, issuerNames, voiceChat,
        exemptions, new BucketPool(), playerNames, auditLog, tickets);

    @BeforeEach
    void setUp() {
        evidence(true);
        when(issuerNames.resolve(eq("staff-1"), any(), any())).thenReturn("Moderator");
        when(playerNames.nameOf(TARGET, TARGET)).thenReturn("Target");
        when(tickets.reportsPlayer("ticket-1", TARGET)).thenReturn(true);
    }

    @Test
    void anAuthorizedCaptureIsAuditedWithItsReasonAndTicket() {
        service.authorize(server, STAFF, TARGET, "  threats in voice  ", "ticket-1");

        verify(auditLog).recordStaffAction(server, AuditActor.named("Moderator"),
            "Started a voice capture of Target for ticket ticket-1: threats in voice");
    }

    @Test
    void aStaffMemberWithoutThePlayerViewRuleAndThePermissionIsRefusedBeforeAnythingIsRecorded() {
        doThrow(new ForbiddenException("no", "PERMISSION_DENIED"))
            .when(authorizer).requirePlayerViewWith(server, STAFF, PermissionService.VOICE_CAPTURE);

        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "reason", null)).isInstanceOf(ForbiddenException.class);

        verify(auditLog, never()).recordStaffAction(any(), any(), anyString());
    }

    @Test
    void aBlankOrLongReasonIsRefused() {
        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "   ", null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "x".repeat(VoiceStaffCaptureService.MAX_REASON_LENGTH + 1), null))
            .isInstanceOf(ValidationException.class);
    }

    @Test
    void evidenceThatIsOffRefusesTheCapture() {
        evidence(false);

        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "reason", null))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_EVIDENCE_DISABLED);
    }

    @Test
    void anExemptPlayerIsNeverCaptured() {
        when(exemptions.exempt(TARGET)).thenReturn(true);

        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "reason", null))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_TARGET_EXEMPT);
        verify(auditLog, never()).recordStaffAction(any(), any(), anyString());
    }

    @Test
    void eachStaffMemberCapturesAtMostTenTimesAnHour() {
        for (int index = 0; index < VoiceStaffCaptureService.CAPTURES_PER_HOUR; index++) {
            service.authorize(server, STAFF, TARGET, "reason", null);
        }

        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "reason", null))
            .isInstanceOf(TooManyRequestsException.class);
        service.authorize(server, CONSOLE, TARGET, "reason", null);
        verify(auditLog).recordStaffAction(server, AuditActor.named(VoiceStaffCaptureService.CONSOLE),
            "Started a voice capture of Target: reason");
    }

    @Test
    void aTicketThatDoesNotReportTheTargetIsRefusedBeforeAnythingIsRecorded() {
        when(tickets.reportsPlayer("ticket-2", TARGET)).thenReturn(false);

        assertThatThrownBy(() -> service.authorize(server, STAFF, TARGET, "reason", "ticket-2"))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CAPTURE_TICKET_MISMATCH);
        verify(auditLog, never()).recordStaffAction(any(), any(), anyString());
    }

    private void evidence(boolean enabled) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        VoiceChatSettings settings = new VoiceChatSettings(defaults.voiceMutes(), enabled, defaults.bufferEveryone(),
            defaults.windowSeconds(), defaults.contextSpeakers(), defaults.maxContextSpeakers(), defaults.memoryShareMb(),
            defaults.clipSeconds(), "", null, null);
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(settings, 1L, Instant.parse("2026-12-23T12:00:00Z")));
    }
}
