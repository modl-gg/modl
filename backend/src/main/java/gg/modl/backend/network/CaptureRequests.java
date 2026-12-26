package gg.modl.backend.network;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.capture.CaptureGrant;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class CaptureRequests implements CaptureGrants {
    private static final String BACKEND_OWNER = "backend";

    private final Clock clock;
    private final PendingRequests<Capture> replays;
    private final PendingRequests<Capture> voiceClips;
    private final PendingRequests<Request> replayStatusQueries;
    private final Map<String, GrantedClip> grantedClips = new LinkedHashMap<>();

    public CaptureRequests(Clock clock) {
        this.clock = clock;
        this.replays = new PendingRequests<>(clock, NetworkLimits.CAPTURE_DEADLINE, NetworkLimits.PENDING_CAPTURES_PER_CORE);
        this.voiceClips = new PendingRequests<>(clock, NetworkLimits.VOICE_CAPTURE_DEADLINE, NetworkLimits.PENDING_CAPTURES_PER_CORE);
        this.replayStatusQueries = new PendingRequests<>(clock, NetworkLimits.REPLAY_STATUS_DEADLINE,
            NetworkLimits.PENDING_REPLAY_STATUS_QUERIES_PER_CORE);
    }

    synchronized boolean track(Request request) {
        return of(request.kind()).track(request.requestId(), request.owner(), request.hostConnectionId(),
            new Capture(request, clock.instant().plus(claimWindowOf(request.kind()))));
    }

    synchronized boolean trackReplayStatusQuery(Request request) {
        return replayStatusQueries.track(request.requestId(), request.owner(), request.hostConnectionId(), request);
    }

    synchronized Optional<Request> complete(String requestId, String hostConnectionId, MediaKind kind) {
        Optional<Request> capture = of(kind).complete(requestId, hostConnectionId).map(entry -> entry.value().request);
        return switch (kind) {
            case REPLAY -> capture.or(() -> replayStatusQueries.complete(requestId, hostConnectionId).map(PendingRequests.Entry::value));
            case VOICE -> capture;
        };
    }

    synchronized List<Request> hostClosed(String hostConnectionId) {
        return requestsOf(Stream.of(replays, voiceClips).flatMap(pending -> pending.responderClosed(hostConnectionId).stream()),
            replayStatusQueries.responderClosed(hostConnectionId));
    }

    synchronized void coreClosed(String coreConnectionId) {
        replays.ownerClosed(coreConnectionId);
        voiceClips.ownerClosed(coreConnectionId);
        replayStatusQueries.ownerClosed(coreConnectionId);
    }

    synchronized List<Request> expire() {
        return requestsOf(Stream.of(replays, voiceClips).flatMap(pending -> pending.expire().stream()), replayStatusQueries.expire());
    }

    @Override
    public synchronized Optional<CaptureGrant> claim(MediaKind kind, String requestId, String serverName, String targetUuid) {
        return of(kind).get(requestId)
            .map(PendingRequests.Entry::value)
            .filter(capture -> capture.isClaimable(clock.instant()) && capture.request.isFor(serverName, targetUuid))
            .map(Capture::claim);
    }

    @Override
    public synchronized void restore(CaptureGrant grant) {
        of(grant.kind()).get(grant.requestId())
            .map(PendingRequests.Entry::value)
            .filter(capture -> capture.request.grant().equals(grant))
            .ifPresent(Capture::release);
    }

    @Override
    public synchronized void recordMedia(CaptureGrant grant, String mediaId) {
        Instant now = clock.instant();
        forgetExpiredClips(now);
        grantedClips.remove(mediaId);
        grantedClips.put(mediaId, new GrantedClip(grant.serverName(), grant.targetUuid(), now.plus(NetworkLimits.VOICE_CLIP_REUSE_WINDOW)));
        Iterator<String> oldest = grantedClips.keySet().iterator();
        while (grantedClips.size() > NetworkLimits.TRACKED_VOICE_CLIPS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    synchronized boolean grantedTo(String mediaId, String serverName, String targetUuid) {
        forgetExpiredClips(clock.instant());
        GrantedClip clip = grantedClips.get(mediaId);
        return clip != null && sameName(clip.serverName(), serverName) && clip.targetUuid().equalsIgnoreCase(targetUuid);
    }

    private void forgetExpiredClips(Instant now) {
        Iterator<GrantedClip> oldest = grantedClips.values().iterator();
        while (oldest.hasNext() && !oldest.next().expiresAt().isAfter(now)) {
            oldest.remove();
        }
    }

    private static boolean sameName(String expected, String actual) {
        return expected.toLowerCase(Locale.ROOT).equals(actual.toLowerCase(Locale.ROOT));
    }

    private static Duration claimWindowOf(MediaKind kind) {
        return switch (kind) {
            case REPLAY -> NetworkLimits.CAPTURE_DEADLINE;
            case VOICE -> NetworkLimits.VOICE_CAPTURE_CLAIM_WINDOW;
        };
    }

    private PendingRequests<Capture> of(MediaKind kind) {
        return switch (kind) {
            case REPLAY -> replays;
            case VOICE -> voiceClips;
        };
    }

    private static List<Request> requestsOf(Stream<PendingRequests.Entry<Capture>> captures,
                                            List<PendingRequests.Entry<Request>> statusQueries) {
        return Stream.concat(captures.map(entry -> entry.value().request), statusQueries.stream().map(PendingRequests.Entry::value))
            .toList();
    }

    record Request(MediaKind kind, String requestId, @Nullable String coreConnectionId, String hostConnectionId,
                   String serverName, String targetUuid, CaptureRequesterKind requesterKind, @Nullable String requesterId,
                   @Nullable String ticketId) {
        static Request fromCore(MediaKind kind, String requestId, NetworkSession core, NetworkSession member, String targetUuid) {
            return new Request(kind, requestId, core.connectionId(), member.connectionId(), member.name(), targetUuid,
                CaptureRequesterKind.CORE, core.instanceId(), null);
        }

        static Request fromBackend(String requestId, NetworkSession host, String targetUuid, @Nullable String ticketId) {
            return new Request(MediaKind.VOICE, requestId, null, host.connectionId(), host.name(), targetUuid,
                CaptureRequesterKind.BACKEND, null, ticketId);
        }

        String owner() {
            return coreConnectionId == null ? BACKEND_OWNER : coreConnectionId;
        }

        boolean isFor(String claimingServer, String claimedTarget) {
            return sameName(serverName, claimingServer) && targetUuid.equalsIgnoreCase(claimedTarget);
        }

        CaptureGrant grant() {
            return new CaptureGrant(kind, requestId, serverName, targetUuid, requesterKind, requesterId, ticketId);
        }
    }

    private record GrantedClip(String serverName, String targetUuid, Instant expiresAt) {
    }

    private static final class Capture {
        private final Request request;
        private final Instant claimableUntil;
        private boolean claimed;

        private Capture(Request request, Instant claimableUntil) {
            this.request = request;
            this.claimableUntil = claimableUntil;
        }

        private boolean isClaimable(Instant now) {
            return !claimed && claimableUntil.isAfter(now);
        }

        private CaptureGrant claim() {
            claimed = true;
            return request.grant();
        }

        private void release() {
            claimed = false;
        }
    }
}
