package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceStaffCaptureService {
    static final int CAPTURES_PER_HOUR = 10;
    static final int MAX_REASON_LENGTH = 200;
    static final String CONSOLE = "Console";
    private static final BucketSpec PER_STAFF = new BucketSpec("VOICE_STAFF_CAPTURE", CAPTURES_PER_HOUR, Duration.ofHours(1));
    private static final String CONSOLE_KEY = "console";
    private static final String RATE_LIMITED_CODE = "VOICE_CAPTURE_LIMIT";

    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final IssuerNameResolver issuerNames;
    private final VoiceChatSettingsStore voiceChat;
    private final VoiceExemptionService exemptions;
    private final BucketPool bucketPool;
    private final VoicePlayerNames playerNames;
    private final LogService auditLog;
    private final TicketEvidenceService tickets;

    public void authorize(Server server, MinecraftIssuer issuer, String targetUuid, String reason,
                          @Nullable String ticketId) {
        issuerAuthorizer.requirePlayerViewWith(server, issuer, PermissionService.VOICE_CAPTURE);
        String trimmed = reason.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw new ValidationException("Give a reason of at most " + MAX_REASON_LENGTH + " characters");
        }
        if (!voiceChat.versioned().data().evidenceEnabled()) {
            throw VoiceFailures.evidenceDisabled();
        }
        String uuid = UuidUtils.normalize(targetUuid);
        if (exemptions.exempt(uuid)) {
            throw VoiceFailures.targetExempt();
        }
        if (ticketId != null && !tickets.reportsPlayer(ticketId, uuid)) {
            throw VoiceFailures.captureTicketMismatch();
        }
        String staffId = issuer.staffId();
        ConsumptionProbe probe = bucketPool.resolveBucket(PER_STAFF, staffId == null ? CONSOLE_KEY : staffId)
            .tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            throw new TooManyRequestsException("At most " + CAPTURES_PER_HOUR + " voice captures per staff member per hour",
                RATE_LIMITED_CODE, Duration.ofNanos(probe.getNanosToWaitForRefill()));
        }
        String staffName = staffId == null ? CONSOLE : issuerNames.resolve(staffId, null, server);
        auditLog.recordStaffAction(server, AuditActor.named(staffName), "Started a voice capture of " + playerNames.nameOf(uuid, uuid)
            + (ticketId == null ? "" : " for ticket " + ticketId) + ": " + trimmed);
    }
}
