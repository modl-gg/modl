package gg.modl.backend.network;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.capture.CaptureGrant;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class CaptureRequests implements CaptureGrants {
    static final String BACKEND_OWNER = "backend";

    private final Clock clock;
    private final Map<String, Pending> byRequestId = new LinkedHashMap<>();
    private final Map<OwnerKind, Integer> countByOwner = new HashMap<>();
    private final Map<String, GrantedClip> grantedClips = new LinkedHashMap<>();

    public CaptureRequests(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean track(Request request) {
        if (byRequestId.containsKey(request.requestId())) {
            return false;
        }
        if (countByOwner.getOrDefault(request.ownerKind(), 0) >= NetworkLimits.PENDING_CAPTURES_PER_CORE) {
            return false;
        }
        Instant now = clock.instant();
        byRequestId.put(request.requestId(), new Pending(request, now.plus(claimWindowOf(request.kind())),
            now.plus(deadlineOf(request.kind()))));
        countByOwner.merge(request.ownerKind(), 1, Integer::sum);
        return true;
    }

    synchronized Optional<Pending> complete(String requestId, String memberConnectionId, MediaKind kind) {
        Pending pending = byRequestId.get(requestId);
        if (pending == null || pending.request().kind() != kind
            || !pending.request().memberConnectionId().equals(memberConnectionId)) {
            return Optional.empty();
        }
        byRequestId.remove(requestId);
        release(pending);
        return Optional.of(pending);
    }

    synchronized List<Pending> memberClosed(String memberConnectionId) {
        return removeWhere(pending -> pending.request().memberConnectionId().equals(memberConnectionId));
    }

    synchronized void coreClosed(String coreConnectionId) {
        removeWhere(pending -> coreConnectionId.equals(pending.request().coreConnectionId()));
    }

    synchronized List<Pending> expire() {
        Instant now = clock.instant();
        return removeWhere(pending -> !pending.deadline().isAfter(now));
    }

    @Override
    public synchronized Optional<CaptureGrant> claim(MediaKind kind, String requestId, String serverName, String targetUuid) {
        Pending pending = byRequestId.get(requestId);
        if (pending == null || pending.claimed() || !pending.claimableUntil().isAfter(clock.instant())) {
            return Optional.empty();
        }
        Request request = pending.request();
        if (request.kind() != kind || !sameName(request.serverName(), serverName)
            || !request.targetUuid().equalsIgnoreCase(targetUuid)) {
            return Optional.empty();
        }
        pending.claimed(true);
        return Optional.of(request.grant());
    }

    @Override
    public synchronized void restore(CaptureGrant grant) {
        Pending pending = byRequestId.get(grant.requestId());
        if (pending != null && pending.request().grant().equals(grant)) {
            pending.claimed(false);
        }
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

    private static Duration deadlineOf(MediaKind kind) {
        return switch (kind) {
            case REPLAY -> NetworkLimits.CAPTURE_DEADLINE;
            case VOICE -> NetworkLimits.VOICE_CAPTURE_DEADLINE;
        };
    }

    private List<Pending> removeWhere(Predicate<Pending> condition) {
        List<Pending> removed = new ArrayList<>();
        for (Iterator<Pending> iterator = byRequestId.values().iterator(); iterator.hasNext(); ) {
            Pending pending = iterator.next();
            if (condition.test(pending)) {
                iterator.remove();
                release(pending);
                removed.add(pending);
            }
        }
        return removed;
    }

    private void release(Pending pending) {
        countByOwner.computeIfPresent(pending.request().ownerKind(), (owner, count) -> count > 1 ? count - 1 : null);
    }

    record Request(MediaKind kind, String requestId, @Nullable String coreConnectionId, String memberConnectionId,
                   String serverName, String targetUuid, CaptureRequesterKind requesterKind, @Nullable String requesterId,
                   @Nullable String ticketId) {
        static Request fromCore(MediaKind kind, String requestId, NetworkSession core, NetworkSession member, String targetUuid) {
            return new Request(kind, requestId, core.connectionId(), member.connectionId(), member.name(), targetUuid,
                CaptureRequesterKind.CORE, core.instanceId(), null);
        }

        static Request fromBackend(String requestId, NetworkSession member, String targetUuid, @Nullable String ticketId) {
            return new Request(MediaKind.VOICE, requestId, null, member.connectionId(), member.name(), targetUuid,
                CaptureRequesterKind.BACKEND, null, ticketId);
        }

        OwnerKind ownerKind() {
            return new OwnerKind(coreConnectionId == null ? BACKEND_OWNER : coreConnectionId, kind);
        }

        CaptureGrant grant() {
            return new CaptureGrant(kind, requestId, serverName, targetUuid, requesterKind, requesterId, ticketId);
        }
    }

    record OwnerKind(String owner, MediaKind kind) {
    }

    private record GrantedClip(String serverName, String targetUuid, Instant expiresAt) {
    }

    static final class Pending {
        private final Request request;
        private final Instant claimableUntil;
        private final Instant deadline;
        private boolean claimed;

        private Pending(Request request, Instant claimableUntil, Instant deadline) {
            this.request = request;
            this.claimableUntil = claimableUntil;
            this.deadline = deadline;
        }

        Request request() {
            return request;
        }

        Instant deadline() {
            return deadline;
        }

        private Instant claimableUntil() {
            return claimableUntil;
        }

        String requestId() {
            return request.requestId();
        }

        private boolean claimed() {
            return claimed;
        }

        private void claimed(boolean value) {
            claimed = value;
        }
    }
}
