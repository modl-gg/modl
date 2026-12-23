package gg.modl.backend.media.share;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareRepository.InsertedShare;
import gg.modl.backend.media.share.ShareableMedia.DerivedShareFile;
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
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MediaShareService {
    public static final int MAX_OPEN_SHARES = 25;
    static final int CLOSED_SHARES_KEPT = 25;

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
        Optional<DerivedShareFile> derived = media.derive(server, subject);
        String token = tokens.issue();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        MediaShare share = new MediaShare(EntityIds.next(), kind, subject.mediaId(), MediaShareTokens.hash(token),
            auditActors.account(server, actorEmail).displayName(), now, expiry.expiresAt(now).orElse(null), null, 0L, null,
            derived.map(DerivedShareFile::storageKey).orElse(null), derived.map(DerivedShareFile::sha256).orElse(null));
        try {
            unitOfWork.write(() -> {
                if (media.shareable(subject.mediaId()).isEmpty()) {
                    throw notFound.get();
                }
                InsertedShare inserted = shares.insertWithinLimit(share, MAX_OPEN_SHARES, CLOSED_SHARES_KEPT, clock.instant());
                if (!inserted.inserted()) {
                    throw new ConflictException("This media has the maximum of " + MAX_OPEN_SHARES + " open share links",
                        MediaShareFailures.SHARE_LIMIT);
                }
                deleteAfterCommit(server, inserted.prunedDerivedKeys());
                auditor.recordStaffAction(server, actorEmail, "Shared " + subject.description() + ", " + expiryText(share));
            });
        } catch (RuntimeException e) {
            derived.ifPresent(file -> storageDeletionService.discard(server, file.storageKey()));
            throw e;
        }
        return new CreatedMediaShare(share, token, media.publicUrl(token));
    }

    public List<MediaShare> list(MediaKind kind, String mediaId, Supplier<RuntimeException> notFound) {
        ShareSubject subject = media(kind).shareable(mediaId).orElseThrow(notFound);
        return shares.listFor(kind, subject.mediaId());
    }

    public List<MediaShare> revoke(Server server, @Nullable String actorEmail, MediaKind kind, String mediaId, String shareId,
                                   Supplier<RuntimeException> notFound) {
        ShareSubject subject = media(kind).shareable(mediaId).orElseThrow(notFound);
        unitOfWork.write(() -> {
            MediaShare share = shares.findFor(kind, subject.mediaId(), shareId)
                .orElseThrow(() -> new ResourceNotFoundException("Share link not found", MediaShareFailures.SHARE_NOT_FOUND));
            if (shares.revoke(share.id(), clock.instant())) {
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

    private void deleteAfterCommit(Server server, List<String> storageKeys) {
        if (!storageKeys.isEmpty()) {
            unitOfWork.afterCommit(() -> storageDeletionService.delete(server, storageKeys));
        }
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
