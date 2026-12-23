package gg.modl.backend.media.attach;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.AttachCandidate.Captured;
import gg.modl.backend.media.attach.AttachCandidate.Unrecorded;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class MediaAttachRule {
    private final Map<MediaKind, AttachableMedia> kinds = new EnumMap<>(MediaKind.class);

    public MediaAttachRule(List<AttachableMedia> attachable) {
        attachable.forEach(media -> kinds.put(media.kind(), media));
    }

    public boolean admits(MediaKind kind, String mediaId, @Nullable String reportedUuid, Optional<MinecraftCredential> member) {
        AttachableMedia media = kinds.get(kind);
        if (media == null || reportedUuid == null) {
            return false;
        }
        return media.find(mediaId)
            .filter(candidate -> candidate.status().attachable())
            .filter(candidate -> sameTarget(candidate.targetUuid(), reportedUuid))
            .filter(candidate -> member.map(credential -> boundTo(candidate, credential)).orElse(true))
            .isPresent();
    }

    private static boolean sameTarget(@Nullable String targetUuid, String reportedUuid) {
        return targetUuid != null && UuidUtils.normalize(targetUuid).equals(UuidUtils.normalize(reportedUuid));
    }

    private static boolean boundTo(AttachCandidate candidate, MinecraftCredential member) {
        return switch (candidate.provenance()) {
            case Unrecorded unused -> true;
            case Captured captured -> captured.captureRequestId() != null && member.keyId() != null
                && member.keyId().equals(captured.uploaderKeyId());
        };
    }
}
