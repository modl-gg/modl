package gg.modl.backend.settings.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgement;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementInput;
import gg.modl.proto.modl.v1.ProcessingAcknowledgementKind;
import java.util.List;

public final class AcknowledgementProtoMapper {
    private AcknowledgementProtoMapper() {
    }

    public static List<gg.modl.proto.modl.v1.ProcessingAcknowledgement> toProto(ProcessingAcknowledgements acknowledgements) {
        return acknowledgements.recorded().stream().map(AcknowledgementProtoMapper::toProto).toList();
    }

    public static List<AcknowledgementInput> toInputs(List<ProcessingAcknowledgementInput> inputs) {
        return inputs.stream()
            .map(input -> new AcknowledgementInput(kind(input.getKind()), input.getTextRevision()))
            .toList();
    }

    private static gg.modl.proto.modl.v1.ProcessingAcknowledgement toProto(ProcessingAcknowledgement acknowledgement) {
        return gg.modl.proto.modl.v1.ProcessingAcknowledgement.newBuilder()
            .setKind(ProcessingAcknowledgementKind.valueOf("PROCESSING_ACKNOWLEDGEMENT_KIND_" + acknowledgement.kind().name()))
            .setTextRevision(acknowledgement.textRevision())
            .setAcknowledgedBy(acknowledgement.acknowledgedBy())
            .setAcknowledgedAt(toTimestamp(acknowledgement.acknowledgedAtInstant()))
            .build();
    }

    private static AcknowledgementKind kind(ProcessingAcknowledgementKind kind) {
        return AcknowledgementKind.valueOf(kind.name().substring("PROCESSING_ACKNOWLEDGEMENT_KIND_".length()));
    }
}
