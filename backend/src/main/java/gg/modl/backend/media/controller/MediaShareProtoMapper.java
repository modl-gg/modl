package gg.modl.backend.media.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.access.MediaAccessEntry;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.proto.modl.v1.CreateMediaShareRequest;
import gg.modl.proto.modl.v1.CreateMediaShareResponse;
import gg.modl.proto.modl.v1.MediaSharesResponse;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class MediaShareProtoMapper {
    private MediaShareProtoMapper() {
    }

    public static MediaShareExpiry expiryOf(CreateMediaShareRequest request, MediaKind expectedKind) {
        if (kindOf(request.getKind()) != expectedKind) {
            throw new ValidationException("The share kind does not match this media");
        }
        return switch (request.getExpiry()) {
            case MEDIA_SHARE_EXPIRY_ONE_DAY -> MediaShareExpiry.ONE_DAY;
            case MEDIA_SHARE_EXPIRY_SEVEN_DAYS -> MediaShareExpiry.SEVEN_DAYS;
            case MEDIA_SHARE_EXPIRY_THIRTY_DAYS -> MediaShareExpiry.THIRTY_DAYS;
            case MEDIA_SHARE_EXPIRY_NEVER -> MediaShareExpiry.NEVER;
            case MEDIA_SHARE_EXPIRY_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose when the link expires");
        };
    }

    public static CreateMediaShareResponse toCreated(CreatedMediaShare created) {
        return CreateMediaShareResponse.newBuilder()
            .setShare(toProto(created.share()))
            .setToken(created.token())
            .setUrl(created.url())
            .build();
    }

    public static MediaSharesResponse toList(List<MediaShare> shares, Set<MediaShareExpiry> expiries) {
        MediaSharesResponse.Builder response = MediaSharesResponse.newBuilder();
        shares.forEach(share -> response.addShares(toProto(share)));
        expiries.stream().sorted().forEach(expiry -> response.addExpiries(toProto(expiry)));
        return response.build();
    }

    public static gg.modl.proto.modl.v1.MediaShareExpiry toProto(MediaShareExpiry expiry) {
        return switch (expiry) {
            case ONE_DAY -> gg.modl.proto.modl.v1.MediaShareExpiry.MEDIA_SHARE_EXPIRY_ONE_DAY;
            case SEVEN_DAYS -> gg.modl.proto.modl.v1.MediaShareExpiry.MEDIA_SHARE_EXPIRY_SEVEN_DAYS;
            case THIRTY_DAYS -> gg.modl.proto.modl.v1.MediaShareExpiry.MEDIA_SHARE_EXPIRY_THIRTY_DAYS;
            case NEVER -> gg.modl.proto.modl.v1.MediaShareExpiry.MEDIA_SHARE_EXPIRY_NEVER;
        };
    }

    public static gg.modl.proto.modl.v1.MediaKind toProto(MediaKind kind) {
        return switch (kind) {
            case REPLAY -> gg.modl.proto.modl.v1.MediaKind.MEDIA_KIND_REPLAY;
            case VOICE -> gg.modl.proto.modl.v1.MediaKind.MEDIA_KIND_VOICE;
        };
    }

    public static gg.modl.proto.modl.v1.MediaStatus toProto(MediaStatus status) {
        return switch (status) {
            case PENDING -> gg.modl.proto.modl.v1.MediaStatus.MEDIA_STATUS_PENDING;
            case COMPLETE -> gg.modl.proto.modl.v1.MediaStatus.MEDIA_STATUS_COMPLETE;
            case FAILED -> gg.modl.proto.modl.v1.MediaStatus.MEDIA_STATUS_FAILED;
        };
    }

    public static gg.modl.proto.modl.v1.MediaAccessEntry toProto(MediaAccessEntry entry) {
        return gg.modl.proto.modl.v1.MediaAccessEntry.newBuilder()
            .setStaffId(entry.staffId())
            .setStaffName(entry.staffName())
            .setAccess(switch (entry.access()) {
                case PLAY -> gg.modl.proto.modl.v1.MediaAccessKind.MEDIA_ACCESS_KIND_PLAY;
                case DOWNLOAD -> gg.modl.proto.modl.v1.MediaAccessKind.MEDIA_ACCESS_KIND_DOWNLOAD;
                case TRANSCRIPT -> gg.modl.proto.modl.v1.MediaAccessKind.MEDIA_ACCESS_KIND_TRANSCRIPT;
            })
            .setAccessedAt(toTimestamp(entry.accessedAt()))
            .build();
    }

    private static MediaKind kindOf(gg.modl.proto.modl.v1.MediaKind kind) {
        return switch (kind) {
            case MEDIA_KIND_REPLAY -> MediaKind.REPLAY;
            case MEDIA_KIND_VOICE -> MediaKind.VOICE;
            case MEDIA_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose what to share");
        };
    }

    private static gg.modl.proto.modl.v1.MediaShare toProto(MediaShare share) {
        gg.modl.proto.modl.v1.MediaShare.Builder proto = gg.modl.proto.modl.v1.MediaShare.newBuilder()
            .setId(share.id())
            .setKind(toProto(share.kind()))
            .setCreatedBy(share.createdBy())
            .setCreatedAt(toTimestamp(share.createdAt()))
            .setViewCount(share.viewCount());
        Instant expiresAt = share.expiresAt();
        if (expiresAt != null) {
            proto.setExpiresAt(toTimestamp(expiresAt));
        }
        Instant revokedAt = share.revokedAt();
        if (revokedAt != null) {
            proto.setRevokedAt(toTimestamp(revokedAt));
        }
        Instant lastViewedAt = share.lastViewedAt();
        if (lastViewedAt != null) {
            proto.setLastViewedAt(toTimestamp(lastViewedAt));
        }
        return proto.build();
    }
}
