package gg.modl.backend.media.share;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.ShareableMedia.PublicFile;
import gg.modl.backend.media.share.ShareableMedia.PublicFileState;
import gg.modl.backend.media.share.ShareableMedia.ShareSubject;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageDeletionService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MediaShareService {
    public static final int MAX_OPEN_SHARES = 25;
    static final int CLOSED_SHARES_KEPT = 25;
    static final int PUBLIC_FILE_ATTEMPTS = 2;

    private final Map<MediaKind, ShareableMedia> kinds = new EnumMap<>(MediaKind.class);
    private final MediaShareRepository shares;
    private final MediaShareTokens tokens;
    private final AuditActors auditActors;
    private final PanelActionAuditor auditor;
    private final MediaShareViews views;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public MediaShareService(List<ShareableMedia> shareable, MediaShareRepository shares, MediaShareTokens tokens,
                             AuditActors auditActors, PanelActionAuditor auditor, MediaShareViews views,
                             StorageDeletionService storageDeletionService, UnitOfWork unitOfWork, Clock clock) {
        shareable.forEach(media -> kinds.put(media.kind(), media));
        this.shares = shares;
        this.tokens = tokens;
        this.auditActors = auditActors;
        this.auditor = auditor;
        this.views = views;
        this.storageDeletionService = storageDeletionService;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public CreatedMediaShare create(Server server, @Nullable String actorEmail, MediaKind kind, String mediaId,
                                    MediaShareExpiry expiry, Supplier<RuntimeException> notFound) {
        ShareableMedia media = media(kind);
        if (!media.expiries().contains(expiry)) {
            throw new ValidationException("This link expiry is not available for this media", MediaShareFailures.EXPIRY_NOT_ALLOWED);
        }
        ShareSubject subject = media.shareable(mediaId).orElseThrow(notFound);
        String token = tokens.issue();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        MediaShare share = new MediaShare(EntityIds.next(), kind, subject.mediaId(), MediaShareTokens.hash(token),
            auditActors.account(server, actorEmail).displayName(), now, expiry.expiresAt(now).orElse(null), null, 0L, null);
        for (int attempt = 0; attempt < PUBLIC_FILE_ATTEMPTS; attempt++) {
            if (insertWithPublicFile(server, actorEmail, media, subject, share, notFound)) {
                return new CreatedMediaShare(share, token, media.publicUrl(token));
            }
        }
        throw new ConflictException("The share link could not be created, try again", MediaShareFailures.SHARE_BUSY);
    }

    private boolean insertWithPublicFile(Server server, @Nullable String actorEmail, ShareableMedia media, ShareSubject subject,
                                         MediaShare share, Supplier<RuntimeException> notFound) {
        Optional<PublicFile> prepared = media.preparePublicFile(server, subject);
        Optional<PublicFile> written = prepared.filter(PublicFile::written);
        try {
            boolean inserted = unitOfWork.write(() -> {
                media.lockForShare(subject.mediaId());
                if (media.shareable(subject.mediaId()).isEmpty()) {
                    throw notFound.get();
                }
                PublicFileState state = prepared.map(file -> media.adoptPublicFile(subject.mediaId(), file))
                    .orElse(PublicFileState.IN_PLACE);
                if (state == PublicFileState.MISSING) {
                    return false;
                }
                if (!shares.insertWithinLimit(share, MAX_OPEN_SHARES, CLOSED_SHARES_KEPT, clock.instant())) {
                    throw new ConflictException("This media has the maximum of " + MAX_OPEN_SHARES + " open share links",
                        MediaShareFailures.SHARE_LIMIT);
                }
                if (state == PublicFileState.SUPERSEDED) {
                    written.ifPresent(file -> unitOfWork.afterCommit(() -> storageDeletionService.discard(server, file.storageKey())));
                }
                auditor.recordStaffAction(server, actorEmail, "Shared " + subject.description() + ", " + expiryText(share));
                return true;
            });
            if (!inserted) {
                written.ifPresent(file -> storageDeletionService.discard(server, file.storageKey()));
            }
            return inserted;
        } catch (RuntimeException e) {
            written.ifPresent(file -> storageDeletionService.discard(server, file.storageKey()));
            throw e;
        }
    }

    public Set<MediaShareExpiry> expiries(MediaKind kind) {
        return media(kind).expiries();
    }

    public List<MediaShare> list(MediaKind kind, String mediaId, Supplier<RuntimeException> notFound) {
        ShareSubject subject = media(kind).shareable(mediaId).orElseThrow(notFound);
        return shares.listFor(kind, subject.mediaId());
    }

    public List<MediaShare> revoke(Server server, @Nullable String actorEmail, MediaKind kind, String mediaId, String shareId,
                                   Supplier<RuntimeException> notFound) {
        ShareSubject subject = media(kind).shareable(mediaId).orElseThrow(notFound);
        ShareableMedia media = media(kind);
        unitOfWork.write(() -> {
            media.lockForShare(subject.mediaId());
            MediaShare share = shares.findFor(kind, subject.mediaId(), shareId)
                .orElseThrow(() -> new ResourceNotFoundException("Share link not found", MediaShareFailures.SHARE_NOT_FOUND));
            Instant now = clock.instant();
            if (shares.revoke(share.id(), now)) {
                releaseUnsharedFile(server, media, subject.mediaId(), now);
                auditor.recordStaffAction(server, actorEmail, "Revoked a share link of " + subject.description());
            }
        });
        return shares.listFor(kind, subject.mediaId());
    }

    public Optional<MediaShare> open(MediaKind kind, String token, String clientNetwork) {
        Optional<MediaShare> opened = openShare(kind, token);
        opened.ifPresent(share -> views.record(share.id(), clientNetwork));
        return opened;
    }

    public Optional<MediaShare> openFile(MediaKind kind, String token) {
        return openShare(kind, token);
    }

    private Optional<MediaShare> openShare(MediaKind kind, String token) {
        if (!MediaShareTokens.wellFormed(token)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return shares.findByTokenHash(MediaShareTokens.hash(token))
            .filter(share -> share.kind() == kind && share.opensAt(now))
            .filter(share -> media(kind).shareable(share.mediaId()).isPresent());
    }

    public long releaseExpiredPublicFiles(Server server, MediaKind kind, List<String> mediaIds) {
        ShareableMedia media = media(kind);
        Instant now = clock.instant();
        Set<String> open = shares.findMediaIdsWithOpenShare(kind, mediaIds, now);
        long released = 0L;
        for (String mediaId : mediaIds.stream().filter(id -> !open.contains(id)).toList()) {
            released += unitOfWork.write(() -> {
                media.lockForShare(mediaId);
                return releaseUnsharedFile(server, media, mediaId, now) ? 1L : 0L;
            });
        }
        return released;
    }

    public List<MediaKind> kindsWithPublicFiles() {
        return List.copyOf(kinds.keySet());
    }

    public List<String> mediaWithPublicFiles(MediaKind kind, @Nullable String afterId, int limit) {
        return media(kind).mediaWithPublicFiles(afterId, limit);
    }

    private boolean releaseUnsharedFile(Server server, ShareableMedia media, String mediaId, Instant now) {
        if (!shares.findMediaIdsWithOpenShare(media.kind(), List.of(mediaId), now).isEmpty()) {
            return false;
        }
        Optional<String> released = media.releasePublicFile(mediaId);
        released.ifPresent(key -> unitOfWork.afterCommit(() -> storageDeletionService.delete(server, List.of(key))));
        return released.isPresent();
    }

    private ShareableMedia media(MediaKind kind) {
        ShareableMedia media = kinds.get(kind);
        if (media == null) {
            throw new IllegalStateException("No shareable media for " + kind);
        }
        return media;
    }

    private static String expiryText(MediaShare share) {
        Instant expiresAt = share.expiresAt();
        return expiresAt == null ? "never expires" : "expires " + expiresAt.truncatedTo(ChronoUnit.MINUTES);
    }
}
