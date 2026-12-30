package gg.modl.backend.screening.controller;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.screening.settings.ScreeningKind;

public final class ScreeningKindProtos {
    private ScreeningKindProtos() {
    }

    public static ScreeningKind fromProto(gg.modl.proto.modl.v1.ScreeningKind kind) {
        return switch (kind) {
            case SCREENING_KIND_MODERATION_API -> ScreeningKind.MODERATION_API;
            case SCREENING_KIND_GUARD_MODEL -> ScreeningKind.GUARD_MODEL;
            case SCREENING_KIND_AI_MODEL -> ScreeningKind.AI_MODEL;
            case SCREENING_KIND_NONE -> ScreeningKind.NONE;
            case SCREENING_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose a screening kind");
        };
    }

    public static gg.modl.proto.modl.v1.ScreeningKind toProto(ScreeningKind kind) {
        return switch (kind) {
            case NONE -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_NONE;
            case MODERATION_API -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_MODERATION_API;
            case GUARD_MODEL -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_GUARD_MODEL;
            case AI_MODEL -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_AI_MODEL;
        };
    }
}
