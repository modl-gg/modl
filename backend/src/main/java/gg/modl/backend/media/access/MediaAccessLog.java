package gg.modl.backend.media.access;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.service.StaffLookupCache;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class MediaAccessLog {
    static final Duration DEDUPLICATION_WINDOW = Duration.ofMinutes(10);
    static final int MAX_TRACKED = 10_000;
    static final String OWNER_ID = "owner";
    public static final int MAX_LISTED = 100;

    private final MediaAccessRepository repository;
    private final StaffLookupCache staffLookup;
    private final AuditActors auditActors;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Map<Access, Instant> recorded = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Access, Instant> eldest) {
            return size() > MAX_TRACKED;
        }
    };

    public MediaAccessLog(MediaAccessRepository repository, StaffLookupCache staffLookup, AuditActors auditActors,
                          UnitOfWork unitOfWork, Clock clock) {
        this.repository = repository;
        this.staffLookup = staffLookup;
        this.auditActors = auditActors;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public void record(Server server, @Nullable String actorEmail, MediaKind kind, String mediaId, MediaAccessKind access) {
        String staffId = actorEmail == null ? OWNER_ID
            : staffLookup.findByEmail(server, actorEmail).map(Staff::getId).filter(id -> !id.isBlank()).orElse(OWNER_ID);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Access claimed = new Access(staffId, kind, mediaId, access);
        if (!claim(claimed, now)) {
            return;
        }
        boolean written = false;
        try {
            String staffName = auditActors.account(server, actorEmail).displayName();
            unitOfWork.write(() -> repository.insert(new MediaAccessEntry(EntityIds.next(), staffId, staffName, kind, mediaId, access, now)));
            written = true;
        } finally {
            if (!written) {
                release(claimed, now);
            }
        }
    }

    public List<MediaAccessEntry> list(MediaKind kind, String mediaId, @Nullable MediaAccessCursor before, int limit) {
        return unitOfWork.read(() -> repository.list(kind, mediaId, before, Math.clamp(limit, 1, MAX_LISTED)));
    }

    private synchronized boolean claim(Access access, Instant now) {
        Instant previous = recorded.get(access);
        if (previous != null && previous.plus(DEDUPLICATION_WINDOW).isAfter(now)) {
            return false;
        }
        recorded.remove(access);
        recorded.put(access, now);
        return true;
    }

    synchronized int tracked() {
        return recorded.size();
    }

    private synchronized void release(Access access, Instant claimedAt) {
        recorded.remove(access, claimedAt);
    }

    private record Access(String staffId, MediaKind kind, String mediaId, MediaAccessKind access) {
    }
}
