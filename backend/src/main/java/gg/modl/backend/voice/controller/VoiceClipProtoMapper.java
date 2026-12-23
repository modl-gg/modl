package gg.modl.backend.voice.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.controller.MediaShareProtoMapper;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.service.VoiceClipDetails;
import gg.modl.backend.voice.service.VoiceDataService.VoiceDataExport;
import gg.modl.backend.voice.service.VoiceDataService.VoiceDataPurge;
import gg.modl.backend.voice.service.VoiceShareService.SharedVoiceClip;
import gg.modl.proto.modl.v1.SharedVoiceClipResponse;
import gg.modl.proto.modl.v1.TranscriptStatus;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceClipPreservation;
import gg.modl.proto.modl.v1.VoiceClipProvenance;
import gg.modl.proto.modl.v1.VoiceClipResponse;
import gg.modl.proto.modl.v1.VoiceDataExportResponse;
import gg.modl.proto.modl.v1.VoiceDataPurgeResponse;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.proto.modl.v1.VoiceTrackSummary;

final class VoiceClipProtoMapper {
    private VoiceClipProtoMapper() {
    }

    static VoiceClipResponse toResponse(VoiceClipDetails details) {
        VoiceClip clip = details.clip();
        VoiceClipResponse.Builder response = VoiceClipResponse.newBuilder()
            .setClipId(clip.id())
            .setTargetUuid(clip.targetUuid())
            .setTargetName(details.targetName())
            .setServerName(clip.serverName())
            .setMcVersion(clip.mcVersion() == null ? "" : clip.mcVersion())
            .setCreatedAt(toTimestamp(clip.createdAt()))
            .setDurationMs(clip.durationMs())
            .setFileSize(clip.fileSize())
            .setFormatVersion(clip.formatVersion() == null ? 0 : clip.formatVersion())
            .setStatus(MediaShareProtoMapper.toProto(clip.status()))
            .setProvenance(provenanceOf(details));
        details.speakers().forEach(speaker -> response.addTracks(trackOf(speaker, details)));
        if (clip.preservedAt() != null) {
            response.setPreserved(VoiceClipPreservation.newBuilder()
                .setPreservedBy(clip.preservedBy() == null ? "" : clip.preservedBy())
                .setReason(clip.preservedReason() == null ? "" : clip.preservedReason())
                .setPreservedAt(toTimestamp(clip.preservedAt())));
        }
        if (clip.minimizedAt() != null) {
            response.setMinimizedAt(toTimestamp(clip.minimizedAt()));
        }
        details.access().forEach(entry -> response.addAccess(MediaShareProtoMapper.toProto(entry)));
        return response.build();
    }

    static SharedVoiceClipResponse toShared(SharedVoiceClip shared) {
        VoiceClip clip = shared.clip();
        return SharedVoiceClipResponse.newBuilder()
            .setTargetName(shared.targetName())
            .setServerName(clip.serverName())
            .setCreatedAt(toTimestamp(clip.createdAt()))
            .setDurationMs(clip.durationMs())
            .setFileSize(shared.fileSize())
            .setFileUrl(shared.fileUrl())
            .build();
    }

    static VoiceDataExportResponse toExport(VoiceDataExport export, String archiveUrl) {
        VoiceDataExportResponse.Builder response = VoiceDataExportResponse.newBuilder()
            .setPlayerUuid(export.playerUuid())
            .setArchiveUrl(archiveUrl)
            .setExpiresAt(toTimestamp(export.expiresAt()));
        export.clips().forEach(clip -> response.addClips(toResponse(clip)));
        return response.build();
    }

    static VoiceDataPurgeResponse toPurge(VoiceDataPurge purge) {
        return VoiceDataPurgeResponse.newBuilder()
            .setDeletedClips(purge.deletedClips())
            .setRewrittenClips(purge.rewrittenClips())
            .setPreservedClips(purge.preservedClips())
            .setFailedClips(purge.failedClips())
            .build();
    }

    private static VoiceTrackSummary trackOf(VoiceClipSpeaker speaker, VoiceClipDetails details) {
        return VoiceTrackSummary.newBuilder()
            .setIndex(speaker.trackIndex())
            .setSpeakerUuid(speaker.speakerUuid())
            .setSpeakerName(details.speakerNames().getOrDefault(speaker.speakerUuid(), speaker.speakerUuid()))
            .setRole(switch (speaker.role()) {
                case TARGET -> VoiceTrackRole.VOICE_TRACK_ROLE_TARGET;
                case REPORTER -> VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER;
                case CONTEXT -> VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT;
            })
            .setSpeechMs(speaker.speechMs())
            .setTranscript(TranscriptStatus.TRANSCRIPT_STATUS_NOT_REQUESTED)
            .build();
    }

    private static VoiceClipProvenance provenanceOf(VoiceClipDetails details) {
        VoiceClip clip = details.clip();
        VoiceClipProvenance.Builder provenance = VoiceClipProvenance.newBuilder()
            .setSha256(clip.sha256() == null ? "" : clip.sha256())
            .setUploaderServer(clip.serverName())
            .setUploaderKeyName(details.uploaderKeyName() == null ? "" : details.uploaderKeyName())
            .setFullTrustUpload(clip.uploaderScope() == ServerKeyScope.FULL)
            .setReason(switch (clip.reason()) {
                case REPORT -> VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT;
                case STAFF -> VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF;
                case LIVE_FLAG -> VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG;
            })
            .setRequesterKind(clip.requesterKind() == CaptureRequesterKind.BACKEND
                ? VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_BACKEND
                : VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
            .setVoicePlugin(VoicePlugin.newBuilder()
                .setKind(switch (clip.voicePlugin()) {
                    case SIMPLE_VOICE_CHAT -> VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT;
                    case PLASMO_VOICE -> VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE;
                })
                .setVersion(clip.voicePluginVersion() == null ? "" : clip.voicePluginVersion()));
        if (details.requesterName() != null) {
            provenance.setRequesterName(details.requesterName());
        }
        if (clip.captureRequestId() != null) {
            provenance.setCaptureRequestId(clip.captureRequestId());
        }
        return provenance.build();
    }
}
