package gg.modl.backend.transcription.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.AiSettingsProtoMapper;
import gg.modl.backend.transcription.probe.TranscriptionProbeResult;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.LiveTranscriptionLimits;
import gg.modl.backend.transcription.settings.TranscriptionConnectionInput;
import gg.modl.backend.transcription.settings.TranscriptionDraft;
import gg.modl.backend.transcription.settings.TranscriptionLimitsWrite;
import gg.modl.backend.transcription.settings.TranscriptionPrices;
import gg.modl.backend.transcription.settings.TranscriptionSettingsUpdate;
import gg.modl.backend.transcription.settings.TranscriptionSettingsView;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import gg.modl.backend.transcription.usage.TranscriptionUsageSnapshot;
import gg.modl.proto.modl.v1.AiConnectionDraft;
import gg.modl.proto.modl.v1.SaveTranscriptionConnectionRequest;
import gg.modl.proto.modl.v1.TranscriptionConnectionDraft;
import gg.modl.proto.modl.v1.TranscriptionConnectionInfo;
import gg.modl.proto.modl.v1.TranscriptionHealth;
import gg.modl.proto.modl.v1.TranscriptionLimits;
import gg.modl.proto.modl.v1.TranscriptionLimitsUpdate;
import gg.modl.proto.modl.v1.TranscriptionProviderInfo;
import gg.modl.proto.modl.v1.TranscriptionSettingsResponse;
import gg.modl.proto.modl.v1.TranscriptionTestResponse;
import gg.modl.proto.modl.v1.UpdateTranscriptionSettingsRequest;
import java.util.List;

final class TranscriptionSettingsProtoMapper {
    private TranscriptionSettingsProtoMapper() {
    }

    static TranscriptionSettingsResponse toResponse(TranscriptionSettingsView view, TranscriptionUsageSnapshot usage, long queuedJobs) {
        TranscriptionSettingsResponse.Builder response = TranscriptionSettingsResponse.newBuilder()
            .setManaged(AiSettingsProtoMapper.managed(view.managed()))
            .setReadiness(AiSettingsProtoMapper.readiness(view.readiness()))
            .setLimits(limits(view.limits()))
            .setLiveLimits(liveLimits(view.liveLimits()))
            .setHealth(health(usage, queuedJobs))
            .setLimitsVersion(view.limitsVersion())
            .setPrices(prices(view.prices()))
            .addAllAcknowledgements(AcknowledgementProtoMapper.toProto(view.acknowledgements()))
            .addAllAcknowledgementRequirements(AcknowledgementProtoMapper.requirements(view.acknowledgementKinds()))
            .addAllHintTerms(view.hintTerms());
        view.providers().forEach(provider -> response.addProviders(provider(provider)));
        view.connections().forEach(connection -> response.addConnections(connection(connection)));
        if (view.activeProvider() != null) {
            response.setActiveProvider(view.activeProvider());
        }
        return response.build();
    }

    static TranscriptionTestResponse toResponse(TranscriptionProbeResult result) {
        TranscriptionTestResponse.Builder response = TranscriptionTestResponse.newBuilder()
            .setSuccess(result.success())
            .setText(result.text())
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

    static TranscriptionConnectionInput toInput(SaveTranscriptionConnectionRequest request) {
        return new TranscriptionConnectionInput(
            request.hasBaseUrl() ? request.getBaseUrl() : null,
            request.hasApiKey() ? request.getApiKey() : null,
            request.hasModel() ? request.getModel() : null,
            request.getLanguagesList(),
            request.getActivate(),
            AcknowledgementProtoMapper.toInputs(request.getAcknowledgementsList()));
    }

    static TranscriptionDraft toDraft(TranscriptionConnectionDraft draft) {
        return toDraft(draft.getConnection(), draft.getLanguagesList());
    }

    static TranscriptionDraft toListingDraft(AiConnectionDraft connection) {
        return toDraft(connection, List.of());
    }

    private static TranscriptionDraft toDraft(AiConnectionDraft connection, List<String> languages) {
        return new TranscriptionDraft(connection.getProvider(),
            connection.hasBaseUrl() ? connection.getBaseUrl() : null,
            connection.hasApiKey() ? connection.getApiKey() : null,
            connection.hasModel() ? connection.getModel() : null,
            languages);
    }

    static TranscriptionSettingsUpdate toUpdate(UpdateTranscriptionSettingsRequest request) {
        return new TranscriptionSettingsUpdate(
            request.hasActiveProvider() ? request.getActiveProvider() : null,
            request.hasLimitsUpdate() ? toLimitsUpdate(request.getLimitsUpdate()) : null,
            AcknowledgementProtoMapper.toInputs(request.getAcknowledgementsList()),
            request.hasHintsUpdate() ? request.getHintsUpdate().getHintTermsList() : null);
    }

    private static TranscriptionLimitsWrite toLimitsUpdate(TranscriptionLimitsUpdate update) {
        TranscriptionLimits limits = update.getLimits();
        gg.modl.proto.modl.v1.LiveTranscriptionLimits live = update.getLiveLimits();
        return new TranscriptionLimitsWrite(update.getExpectedVersion(),
            new TranscriptionUsageLimits(limits.getMinutesPerHour(), limits.getMinutesPerDay(), limits.getConcurrentJobs(),
                limits.getMaxMinutesPerClip(), limits.getAutoPerReporterPerHour(), limits.getManualPerStaffPerHour()),
            new LiveTranscriptionLimits(live.getMinutesPerHour(), live.getMinutesPerDay(), live.getConcurrentJobs()),
            new TranscriptionPrices(update.hasPrices() && update.getPrices().hasPerAudioMinute()
                ? update.getPrices().getPerAudioMinute() : null));
    }

    private static TranscriptionProviderInfo provider(TranscriptionProviderDefinition provider) {
        TranscriptionCapabilities capabilities = provider.capabilities();
        TranscriptionProviderInfo.Builder info = TranscriptionProviderInfo.newBuilder()
            .setId(provider.id())
            .setDisplayName(provider.displayName())
            .setGroup(AiSettingsProtoMapper.group(provider.group()))
            .setDefaultBaseUrl(provider.defaultBaseUrl().map(Object::toString).orElse(""))
            .setBaseUrlEditable(provider.editableBaseUrl())
            .setApiKeyRequired(provider.requiresKey())
            .setListsModels(provider.listsModels())
            .setCapabilities(gg.modl.proto.modl.v1.TranscriptionCapabilities.newBuilder()
                .setSegmentTimestamps(capabilities.segmentTimestamps())
                .setSpeechProbability(capabilities.speechProbability())
                .setModelTranscriber(capabilities.modelTranscriber())
                .setTrainsOnDataByDefault(capabilities.trainsOnDataByDefault()));
        if (provider.keyPage() != null) {
            info.setKeyPageUrl(provider.keyPage().toString());
        }
        return info.build();
    }

    private static TranscriptionConnectionInfo connection(TranscriptionSettingsView.ConnectionInfo connection) {
        TranscriptionConnectionInfo.Builder info = TranscriptionConnectionInfo.newBuilder()
            .setProvider(connection.provider())
            .setBaseUrl(connection.baseUrl())
            .setHasApiKey(connection.hasApiKey())
            .addAllLanguages(connection.languages())
            .setResolvedScope(AiSettingsProtoMapper.scope(connection.resolvedScope()));
        if (connection.model() != null) {
            info.setModel(connection.model());
        }
        if (connection.verifiedAt() != null) {
            info.setVerifiedAt(toTimestamp(connection.verifiedAt()));
        }
        return info.build();
    }

    private static TranscriptionLimits limits(TranscriptionUsageLimits limits) {
        return TranscriptionLimits.newBuilder()
            .setMinutesPerHour(limits.minutesPerHour())
            .setMinutesPerDay(limits.minutesPerDay())
            .setConcurrentJobs(limits.concurrentJobs())
            .setMaxMinutesPerClip(limits.maxMinutesPerClip())
            .setAutoPerReporterPerHour(limits.autoPerReporterPerHour())
            .setManualPerStaffPerHour(limits.manualPerStaffPerHour())
            .build();
    }

    private static gg.modl.proto.modl.v1.LiveTranscriptionLimits liveLimits(LiveTranscriptionLimits limits) {
        return gg.modl.proto.modl.v1.LiveTranscriptionLimits.newBuilder()
            .setMinutesPerHour(limits.minutesPerHour())
            .setMinutesPerDay(limits.minutesPerDay())
            .setConcurrentJobs(limits.concurrentJobs())
            .build();
    }

    private static gg.modl.proto.modl.v1.TranscriptionPrices prices(TranscriptionPrices prices) {
        gg.modl.proto.modl.v1.TranscriptionPrices.Builder proto = gg.modl.proto.modl.v1.TranscriptionPrices.newBuilder();
        if (prices.perAudioMinute() != null) {
            proto.setPerAudioMinute(prices.perAudioMinute());
        }
        return proto.build();
    }

    private static TranscriptionHealth health(TranscriptionUsageSnapshot usage, long queuedJobs) {
        CapabilityLane.LaneView report = usage.report();
        TranscriptionHealth.Builder health = TranscriptionHealth.newBuilder()
            .setQueuedJobs(Math.toIntExact(Math.min(Integer.MAX_VALUE, queuedJobs)))
            .setReportSecondsThisHour(usage.reportSecondsThisHour())
            .setReportSecondsToday(usage.reportSecondsToday())
            .setLiveSecondsThisHour(usage.liveSecondsThisHour())
            .setLiveSecondsToday(usage.liveSecondsToday());
        if (report.lastSuccessAt() != null) {
            health.setLastSuccessAt(toTimestamp(report.lastSuccessAt()));
        }
        if (report.lastFailure() != null) {
            health.setLastFailure(AiSettingsProtoMapper.failure(report.lastFailure()));
        }
        if (report.lastFailureAt() != null) {
            health.setLastFailureAt(toTimestamp(report.lastFailureAt()));
        }
        if (report.pausedUntil() != null) {
            health.setPausedUntil(toTimestamp(report.pausedUntil()));
        }
        return health.build();
    }
}
