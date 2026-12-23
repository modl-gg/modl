package gg.modl.backend.settings.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgement;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.proto.modl.v1.AcknowledgementRequirement;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementInput;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementKind;
import java.util.Collection;
import java.util.List;

public final class AcknowledgementProtoMapper {
    private AcknowledgementProtoMapper() {
    }

    public static List<gg.modl.proto.modl.v1.ProcessingAcknowledgement> toProto(ProcessingAcknowledgements acknowledgements) {
        return acknowledgements.recorded().stream().map(AcknowledgementProtoMapper::toProto).toList();
    }

    public static List<AcknowledgementRequirement> requirements(Collection<AcknowledgementKind> kinds) {
        return kinds.stream()
            .sorted()
            .map(kind -> AcknowledgementRequirement.newBuilder().setKind(toProto(kind)).setTextRevision(kind.textRevision()).build())
            .toList();
    }

    public static List<AcknowledgementInput> toInputs(List<ProcessingAcknowledgementInput> inputs) {
        return inputs.stream()
            .map(input -> new AcknowledgementInput(kind(input.getKind()), input.getTextRevision(),
                input.getSubject().isEmpty() ? null : input.getSubject()))
            .toList();
    }

    private static gg.modl.proto.modl.v1.ProcessingAcknowledgement toProto(ProcessingAcknowledgement acknowledgement) {
        gg.modl.proto.modl.v1.ProcessingAcknowledgement.Builder builder = gg.modl.proto.modl.v1.ProcessingAcknowledgement.newBuilder()
            .setKind(toProto(acknowledgement.kind()))
            .setTextRevision(acknowledgement.textRevision())
            .setAcknowledgedBy(acknowledgement.acknowledgedBy())
            .setAcknowledgedAt(toTimestamp(acknowledgement.acknowledgedAtInstant()));
        if (acknowledgement.subject() != null) {
            builder.setSubject(acknowledgement.subject());
        }
        return builder.build();
    }

    static ProcessingAcknowledgementKind toProto(AcknowledgementKind kind) {
        return switch (kind) {
            case VOICE_EVIDENCE -> ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_VOICE_EVIDENCE;
            case REPORT_TRANSCRIPTION -> ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_REPORT_TRANSCRIPTION;
            case LIVE_TRANSCRIPTION -> ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_LIVE_TRANSCRIPTION;
            case PUBLIC_SCREENING -> ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_PUBLIC_SCREENING;
            case PROVIDER_TRAINING -> ProcessingAcknowledgementKind.PROCESSING_ACKNOWLEDGEMENT_KIND_PROVIDER_TRAINING;
        };
    }

    static AcknowledgementKind kind(ProcessingAcknowledgementKind kind) {
        return switch (kind) {
            case PROCESSING_ACKNOWLEDGEMENT_KIND_VOICE_EVIDENCE -> AcknowledgementKind.VOICE_EVIDENCE;
            case PROCESSING_ACKNOWLEDGEMENT_KIND_REPORT_TRANSCRIPTION -> AcknowledgementKind.REPORT_TRANSCRIPTION;
            case PROCESSING_ACKNOWLEDGEMENT_KIND_LIVE_TRANSCRIPTION -> AcknowledgementKind.LIVE_TRANSCRIPTION;
            case PROCESSING_ACKNOWLEDGEMENT_KIND_PUBLIC_SCREENING -> AcknowledgementKind.PUBLIC_SCREENING;
            case PROCESSING_ACKNOWLEDGEMENT_KIND_PROVIDER_TRAINING -> AcknowledgementKind.PROVIDER_TRAINING;
            case PROCESSING_ACKNOWLEDGEMENT_KIND_UNSPECIFIED, UNRECOGNIZED ->
                throw new ValidationException("Choose an acknowledgement kind");
        };
    }
}
