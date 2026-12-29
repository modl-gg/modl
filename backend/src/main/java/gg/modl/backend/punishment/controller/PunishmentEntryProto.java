package gg.modl.backend.punishment.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.legacyStruct;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.longValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import com.google.protobuf.Struct;
import gg.modl.backend.punishment.dto.response.PunishmentEvidenceView;
import gg.modl.backend.punishment.dto.response.PunishmentModificationView;
import gg.modl.backend.punishment.dto.response.PunishmentNoteView;
import gg.modl.proto.modl.v1.PunishmentEvidence;
import gg.modl.proto.modl.v1.PunishmentModification;
import gg.modl.proto.modl.v1.PunishmentNote;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PunishmentEntryProto {
    private PunishmentEntryProto() {
    }

    public static PunishmentModification modification(PunishmentModificationView modification) {
        PunishmentModification.Builder builder = accountModification(modification).toBuilder()
            .setReason(stringValue(modification.reason()));
        setOptionalString(builder::setIssuerName, modification.issuerName());
        setOptionalString(builder::setIssuerId, modification.issuerId());
        setOptionalString(builder::setAppealTicketId, modification.appealTicketId());
        if (modification.data() != null) {
            builder.setData(legacyStruct(modification.data()));
        }
        return builder.build();
    }

    public static PunishmentNote note(PunishmentNoteView note) {
        PunishmentNote.Builder builder = accountNote(note).toBuilder();
        setOptionalString(builder::setIssuerId, note.issuerId());
        return builder.build();
    }

    public static PunishmentEvidence evidence(PunishmentEvidenceView evidence) {
        PunishmentEvidence.Builder builder = accountEvidence(evidence).toBuilder();
        setOptionalString(builder::setUploadedById, evidence.uploadedById());
        return builder.build();
    }

    public static PunishmentModification accountModification(PunishmentModificationView modification) {
        PunishmentModification.Builder builder = PunishmentModification.newBuilder()
            .setId(stringValue(modification.id()))
            .setType(stringValue(modification.type()))
            .setDate(longValue(modification.date()));
        setOptionalLong(builder::setEffectiveDuration, modification.effectiveDuration());
        return builder.build();
    }

    public static PunishmentNote accountNote(PunishmentNoteView note) {
        PunishmentNote.Builder builder = PunishmentNote.newBuilder()
            .setId(stringValue(note.id()))
            .setText(stringValue(note.text()))
            .setDate(longValue(note.date()));
        setOptionalString(builder::setIssuerName, note.issuerName());
        return builder.build();
    }

    public static PunishmentEvidence accountEvidence(PunishmentEvidenceView evidence) {
        PunishmentEvidence.Builder builder = PunishmentEvidence.newBuilder()
            .setType(stringValue(evidence.type()))
            .setUploadedAt(longValue(evidence.uploadedAt()));
        setOptionalString(builder::setText, evidence.text());
        setOptionalString(builder::setUrl, evidence.url());
        setOptionalString(builder::setUploadedBy, evidence.uploadedBy());
        setOptionalString(builder::setFileName, evidence.fileName());
        setOptionalString(builder::setFileType, evidence.fileType());
        setOptionalLong(builder::setFileSize, evidence.fileSize());
        return builder.build();
    }

    static Struct legacyModification(PunishmentModificationView modification) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", modification.id());
        fields.put("type", modification.type());
        fields.put("date", modification.date());
        fields.put("issuerName", modification.issuerName());
        fields.put("reason", modification.reason());
        fields.put("effectiveDuration", modification.effectiveDuration());
        fields.put("data", modification.data());
        return legacyStruct(fields);
    }

    static Struct legacyNote(PunishmentNoteView note) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", note.id());
        fields.put("text", note.text());
        fields.put("issuerName", note.issuerName());
        fields.put("date", note.date());
        return legacyStruct(fields);
    }

    static Struct legacyEvidence(PunishmentEvidenceView evidence) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", evidence.text());
        fields.put("url", evidence.url());
        fields.put("type", evidence.type());
        fields.put("uploadedBy", evidence.uploadedBy());
        fields.put("uploadedAt", evidence.uploadedAt());
        fields.put("fileName", evidence.fileName());
        fields.put("fileType", evidence.fileType());
        fields.put("fileSize", evidence.fileSize());
        return legacyStruct(fields);
    }
}
