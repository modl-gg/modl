package gg.modl.backend.voice.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.SettingsMetaMapper;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsChange;
import gg.modl.backend.voice.settings.VoiceContextSpeakers;
import gg.modl.backend.voice.settings.VoiceEvidenceAcknowledgement;
import gg.modl.backend.voice.settings.VoiceMutesMode;
import gg.modl.backend.voice.settings.VoiceSettingsProtos;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.proto.modl.v1.ProcessingAcknowledgement;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementInput;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementKind;
import gg.modl.proto.modl.v1.UpdateVoiceChatSettingsRequest;
import gg.modl.proto.modl.v1.VoiceChatSettingsEnvelope;
import gg.modl.proto.modl.v1.VoiceContextPolicy;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class VoiceChatSettingsProtoMapper {
    private VoiceChatSettingsProtoMapper() {
    }

    static VoiceChatSettingsEnvelope toEnvelope(VersionedSettings<VoiceChatSettings> versioned) {
        VoiceChatSettings settings = versioned.data();
        VoiceChatSettingsEnvelope.Builder envelope = VoiceChatSettingsEnvelope.newBuilder()
            .setData(gg.modl.proto.modl.v1.VoiceChatSettings.newBuilder()
                .setVoiceMutes(toProto(settings.voiceMutes()))
                .setEvidenceEnabled(settings.evidenceEnabled())
                .setBufferEveryone(settings.bufferEveryone())
                .setWindowSeconds(settings.windowSeconds())
                .setContextSpeakers(VoiceSettingsProtos.toProto(settings.contextSpeakers()))
                .setMaxContextSpeakers(settings.maxContextSpeakers())
                .setMemoryShareMb(settings.memoryShareMb())
                .setClipSeconds(settings.clipSeconds())
                .setPrivacyContact(settings.privacyContact()))
            .setMeta(SettingsMetaMapper.toSettingsMeta(versioned))
            .addAllAcknowledgementRequirements(AcknowledgementProtoMapper.requirements(Set.of(AcknowledgementKind.VOICE_EVIDENCE)));
        Long chosenAt = settings.evidenceChoiceMadeAt();
        if (chosenAt != null) {
            envelope.setEvidenceChoiceMadeAt(toTimestamp(chosenAt));
        }
        VoiceEvidenceAcknowledgement acknowledgement = settings.evidenceAcknowledgement();
        if (acknowledgement != null) {
            envelope.addAcknowledgements(ProcessingAcknowledgement.newBuilder()
                .setKind(ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_VOICE_EVIDENCE)
                .setTextRevision(acknowledgement.textRevision())
                .setAcknowledgedBy(acknowledgement.acknowledgedBy())
                .setAcknowledgedAt(toTimestamp(acknowledgement.acknowledgedAt())));
        }
        return envelope.build();
    }

    static VoiceChatSettingsChange fromProto(UpdateVoiceChatSettingsRequest request) {
        VoiceChatSettingsChange.VoiceChatSettingsChangeBuilder change = VoiceChatSettingsChange.builder();
        if (request.hasVoiceMutes()) {
            change.voiceMutes(fromProto(request.getVoiceMutes()));
        }
        if (request.hasEvidenceEnabled()) {
            change.evidenceEnabled(request.getEvidenceEnabled());
        }
        if (request.hasBufferEveryone()) {
            change.bufferEveryone(request.getBufferEveryone());
        }
        if (request.hasWindowSeconds()) {
            change.windowSeconds(saturated(request.getWindowSeconds()));
        }
        if (request.hasContextSpeakers()) {
            change.contextSpeakers(fromProto(request.getContextSpeakers()));
        }
        if (request.hasMaxContextSpeakers()) {
            change.maxContextSpeakers(saturated(request.getMaxContextSpeakers()));
        }
        if (request.hasMemoryShareMb()) {
            change.memoryShareMb(saturated(request.getMemoryShareMb()));
        }
        if (request.hasClipSeconds()) {
            change.clipSeconds(saturated(request.getClipSeconds()));
        }
        if (request.hasPrivacyContact()) {
            change.privacyContact(request.getPrivacyContact());
        }
        change.evidenceAcknowledgementRevision(evidenceAcknowledgementRevision(request));
        return change.build();
    }

    private static @Nullable Integer evidenceAcknowledgementRevision(UpdateVoiceChatSettingsRequest request) {
        Integer revision = null;
        for (ProcessingAcknowledgementInput input : request.getAcknowledgementsList()) {
            if (input.getKind() != ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_VOICE_EVIDENCE) {
                throw new ValidationException("Only the voice evidence acknowledgement is given here");
            }
            revision = saturated(input.getTextRevision());
        }
        return revision;
    }

    private static gg.modl.proto.modl.v1.VoiceMutesMode toProto(VoiceMutesMode mode) {
        return switch (mode) {
            case ENFORCE -> gg.modl.proto.modl.v1.VoiceMutesMode.VOICE_MUTES_MODE_ENFORCE;
            case OFF -> gg.modl.proto.modl.v1.VoiceMutesMode.VOICE_MUTES_MODE_OFF;
        };
    }

    private static VoiceMutesMode fromProto(gg.modl.proto.modl.v1.VoiceMutesMode mode) {
        return switch (mode) {
            case VOICE_MUTES_MODE_ENFORCE -> VoiceMutesMode.ENFORCE;
            case VOICE_MUTES_MODE_OFF -> VoiceMutesMode.OFF;
            case VOICE_MUTES_MODE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Unknown voice mutes mode");
        };
    }

    private static VoiceContextSpeakers fromProto(VoiceContextPolicy policy) {
        return switch (policy) {
            case VOICE_CONTEXT_POLICY_TARGET_ONLY -> VoiceContextSpeakers.TARGET_ONLY;
            case VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION -> VoiceContextSpeakers.TARGET_AND_CONVERSATION;
            case VOICE_CONTEXT_POLICY_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Unknown context speaker policy");
        };
    }

    private static int saturated(int unsigned) {
        return unsigned < 0 ? Integer.MAX_VALUE : unsigned;
    }
}
