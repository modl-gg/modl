package gg.modl.backend.screening.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.screening.probe.ScreeningProbeResult;
import gg.modl.backend.screening.settings.ScreenUsageLimits;
import gg.modl.backend.screening.settings.ScreeningConnectionInput;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.screening.settings.ScreeningLimitsWrite;
import gg.modl.backend.screening.settings.ScreeningSettingsView;
import gg.modl.backend.screening.usage.ScreeningHealthView;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.AiSettingsProtoMapper;
import gg.modl.proto.modl.v1.AiConnectionDraft;
import gg.modl.proto.modl.v1.SaveScreeningConnectionRequest;
import gg.modl.proto.modl.v1.ScreeningConnectionInfo;
import gg.modl.proto.modl.v1.ScreeningHealth;
import gg.modl.proto.modl.v1.ScreeningLimits;
import gg.modl.proto.modl.v1.ScreeningLimitsUpdate;
import gg.modl.proto.modl.v1.ScreeningManagedFields;
import gg.modl.proto.modl.v1.ScreeningSettingsResponse;
import gg.modl.proto.modl.v1.ScreeningTestResponse;

final class ScreeningSettingsProtoMapper {
    private ScreeningSettingsProtoMapper() {
    }

    static ScreeningSettingsResponse toResponse(ScreeningSettingsView view, ScreeningHealthView health) {
        return ScreeningSettingsResponse.newBuilder()
            .setConnection(connection(view))
            .setManaged(managed(view.managed()))
            .setReadiness(AiSettingsProtoMapper.readiness(view.readiness()))
            .setLimits(limits(view.limits()))
            .setLimitsVersion(view.limitsVersion())
            .setHealth(health(health))
            .addAllAcknowledgements(AcknowledgementProtoMapper.toProto(view.acknowledgements()))
            .addAllAcknowledgementRequirements(AcknowledgementProtoMapper.requirements(view.acknowledgementKinds()))
            .addAllCategories(view.categories())
            .build();
    }

    static ScreeningTestResponse toResponse(ScreeningProbeResult result) {
        ScreeningTestResponse.Builder response = ScreeningTestResponse.newBuilder()
            .setSuccess(result.success())
            .setLatencyMs(result.latency().toMillis())
            .setResolvedScope(AiSettingsProtoMapper.scope(result.resolvedScope()));
        if (result.failure() != null) {
            response.setFailure(AiSettingsProtoMapper.failure(result.failure()));
        }
        if (result.upstreamStatus() != null) {
            response.setUpstreamStatus(result.upstreamStatus());
        }
        return response.build();
    }

    static ScreeningConnectionInput toInput(SaveScreeningConnectionRequest request) {
        return new ScreeningConnectionInput(kind(request.getKind()),
            request.hasModerationApiKey() ? request.getModerationApiKey() : null,
            request.hasGuardBaseUrl() ? request.getGuardBaseUrl() : null,
            request.hasGuardKey() ? request.getGuardKey() : null,
            request.hasGuardModel() ? request.getGuardModel() : null);
    }

    static ScreeningConnectionInput toListingInput(AiConnectionDraft draft) {
        if (ScreeningKind.ofProvider(draft.getProvider()) != ScreeningKind.GUARD_MODEL) {
            throw new ValidationException("Only a guard model lists its models");
        }
        return new ScreeningConnectionInput(ScreeningKind.GUARD_MODEL, null,
            draft.hasBaseUrl() ? draft.getBaseUrl() : null,
            draft.hasApiKey() ? draft.getApiKey() : null,
            draft.hasModel() ? draft.getModel() : null);
    }

    static ScreeningLimitsWrite toLimitsUpdate(ScreeningLimitsUpdate update) {
        ScreeningLimits limits = update.getLimits();
        return new ScreeningLimitsWrite(update.getExpectedVersion(),
            new ScreenUsageLimits(limits.getLinesPerDay(), limits.getTokensPerDay(), limits.getConcurrentCalls()));
    }

    private static ScreeningKind kind(gg.modl.proto.modl.v1.ScreeningKind kind) {
        return switch (kind) {
            case SCREENING_KIND_MODERATION_API -> ScreeningKind.MODERATION_API;
            case SCREENING_KIND_GUARD_MODEL -> ScreeningKind.GUARD_MODEL;
            case SCREENING_KIND_NONE -> ScreeningKind.NONE;
            case SCREENING_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose a screening kind");
        };
    }

    private static gg.modl.proto.modl.v1.ScreeningKind kind(ScreeningKind kind) {
        return switch (kind) {
            case NONE -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_NONE;
            case MODERATION_API -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_MODERATION_API;
            case GUARD_MODEL -> gg.modl.proto.modl.v1.ScreeningKind.SCREENING_KIND_GUARD_MODEL;
        };
    }

    private static ScreeningConnectionInfo connection(ScreeningSettingsView view) {
        ScreeningConnectionInfo.Builder info = ScreeningConnectionInfo.newBuilder()
            .setKind(kind(view.kind()))
            .setHasModerationApiKey(view.hasModerationApiKey())
            .setGuardBaseUrl(view.guardBaseUrl() == null ? "" : view.guardBaseUrl())
            .setHasGuardKey(view.hasGuardKey())
            .setResolvedScope(AiSettingsProtoMapper.scope(view.resolvedScope()));
        if (view.guardModel() != null) {
            info.setGuardModel(view.guardModel());
        }
        if (view.verifiedAt() != null) {
            info.setVerifiedAt(toTimestamp(view.verifiedAt()));
        }
        return info.build();
    }

    private static ScreeningManagedFields managed(CapabilityEnvironment.Managed managed) {
        return ScreeningManagedFields.newBuilder()
            .setKind(managed.provider())
            .setApiKey(managed.apiKey())
            .setBaseUrl(managed.baseUrl())
            .setModel(managed.model())
            .build();
    }

    private static ScreeningLimits limits(ScreenUsageLimits limits) {
        return ScreeningLimits.newBuilder()
            .setLinesPerDay(limits.linesPerDay())
            .setTokensPerDay(limits.tokensPerDay())
            .setConcurrentCalls(limits.concurrentCalls())
            .build();
    }

    private static ScreeningHealth health(ScreeningHealthView view) {
        CapabilityLane.LaneView lane = view.lane();
        ScreeningHealth.Builder health = ScreeningHealth.newBuilder()
            .setLinesToday(view.linesToday())
            .setTokensToday(view.tokensToday())
            .setRequestsToday(view.requestsToday());
        if (lane.lastSuccessAt() != null) {
            health.setLastSuccessAt(toTimestamp(lane.lastSuccessAt()));
        }
        if (lane.lastFailure() != null) {
            health.setLastFailure(AiSettingsProtoMapper.failure(lane.lastFailure()));
        }
        if (lane.lastFailureAt() != null) {
            health.setLastFailureAt(toTimestamp(lane.lastFailureAt()));
        }
        if (lane.pausedUntil() != null) {
            health.setPausedUntil(toTimestamp(lane.pausedUntil()));
        }
        return health.build();
    }
}
