package gg.modl.backend.settings.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.intValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.OffenseLevelDurations;
import gg.modl.backend.settings.data.PunishmentDurations;
import gg.modl.backend.settings.data.PunishmentPoints;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.proto.modl.v1.PunishmentTypesResponse;
import org.jspecify.annotations.Nullable;
import java.util.List;

final class MinecraftPunishmentTypeProtoMapper {
    private MinecraftPunishmentTypeProtoMapper() {
    }

    static PunishmentTypesResponse toPunishmentTypesResponse(int status, List<PunishmentType> types) {
        PunishmentTypesResponse.Builder response = PunishmentTypesResponse.newBuilder()
            .setStatus(status);
        types.stream()
            .map(MinecraftPunishmentTypeProtoMapper::toPunishmentTypeData)
            .forEach(response::addData);
        return response.build();
    }

    private static PunishmentTypesResponse.PunishmentTypeData toPunishmentTypeData(PunishmentType type) {
        PunishmentTypesResponse.PunishmentTypeData.Builder builder = PunishmentTypesResponse.PunishmentTypeData
            .newBuilder()
            .setName(stringValue(type.getName()))
            .setCategory(stringValue(type.getCategory()))
            .setStaffDescription(stringValue(type.getStaffDescription()))
            .setPlayerDescription(stringValue(type.getPlayerDescription()))
            .setDurations(toDurations(durationsInEffect(type)))
            .setPoints(toPoints(type.getPoints()))
            .setId(intValue(type.getId()))
            .setOrdinal(intValue(type.getOrdinal()))
            .setIsCustomizable(type.isCustomizable());

        if (type.getCustomPoints() != null) {
            builder.setCustomPoints(type.getCustomPoints());
        }
        if (type.getCanBeAltBlocking() != null) {
            builder.setCanBeAltBlocking(type.getCanBeAltBlocking());
        }
        if (type.getCanBeStatWiping() != null) {
            builder.setCanBeStatWiping(type.getCanBeStatWiping());
        }
        if (type.getSingleSeverityPunishment() != null) {
            builder.setSingleSeverityPunishment(type.getSingleSeverityPunishment());
        }
        if (type.getPermanentUntilSkinChange() != null) {
            builder.setPermanentUntilSkinChange(type.getPermanentUntilSkinChange());
        }
        if (type.getPermanentUntilUsernameChange() != null) {
            builder.setPermanentUntilUsernameChange(type.getPermanentUntilUsernameChange());
        }
        type.voiceToggleDefault().ifPresent(builder::setVoiceToggleDefault);

        return builder.build();
    }

    private static @Nullable PunishmentDurations durationsInEffect(PunishmentType type) {
        return type.isSingleSeverityPunishment() && !type.restrictsIdentity() && type.getSingleSeverityDurations() != null
            ? new PunishmentDurations(null, type.getSingleSeverityDurations(), null)
            : type.getDurations();
    }

    private static Struct toDurations(@Nullable PunishmentDurations durations) {
        Struct.Builder builder = Struct.newBuilder();
        if (durations == null) {
            return builder.build();
        }
        putLevels(builder, "low", durations.low());
        putLevels(builder, "regular", durations.regular());
        putLevels(builder, "severe", durations.severe());
        return builder.build();
    }

    private static void putLevels(Struct.Builder builder, String severity, @Nullable OffenseLevelDurations durations) {
        if (durations != null) {
            putStruct(builder, severity, toOffenseLevelDurations(durations));
        }
    }

    private static Struct toOffenseLevelDurations(OffenseLevelDurations durations) {
        Struct.Builder builder = Struct.newBuilder();
        putStruct(builder, "first", toDurationDetail(durations.first()));
        putStruct(builder, "medium", toDurationDetail(durations.medium()));
        putStruct(builder, "habitual", toDurationDetail(durations.habitual()));
        return builder.build();
    }

    private static Struct toDurationDetail(@Nullable DurationDetail detail) {
        Struct.Builder builder = Struct.newBuilder();
        if (detail == null) {
            return builder.build();
        }
        putNumber(builder, "value", detail.value());
        putString(builder, "unit", detail.unit());
        putString(builder, "type", detail.type());
        return builder.build();
    }

    private static Struct toPoints(@Nullable PunishmentPoints points) {
        Struct.Builder builder = Struct.newBuilder();
        if (points == null) {
            return builder.build();
        }
        putNumber(builder, "low", points.low());
        putNumber(builder, "regular", points.regular());
        putNumber(builder, "severe", points.severe());
        return builder.build();
    }

    private static void putStruct(Struct.Builder builder, String key, Struct value) {
        builder.putFields(key, Value.newBuilder().setStructValue(value).build());
    }

    private static void putNumber(Struct.Builder builder, String key, int value) {
        builder.putFields(key, Value.newBuilder().setNumberValue(value).build());
    }

    private static void putString(Struct.Builder builder, String key, @Nullable String value) {
        builder.putFields(key, Value.newBuilder().setStringValue(stringValue(value)).build());
    }
}
