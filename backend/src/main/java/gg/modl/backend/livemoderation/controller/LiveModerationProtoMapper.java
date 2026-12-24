package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationProtos;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsChange;
import gg.modl.backend.livemoderation.settings.LiveOutcomeMode;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import gg.modl.backend.livemoderation.settings.LiveRulesProtos;
import gg.modl.backend.livemoderation.settings.LiveScreenPolicy;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.screening.controller.ScreeningKindProtos;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.SettingsMetaMapper;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.chat.rules.Heuristic;
import gg.modl.proto.modl.v1.LiveAlertRule;
import gg.modl.proto.modl.v1.LiveBounds;
import gg.modl.proto.modl.v1.LiveEscalationSettings;
import gg.modl.proto.modl.v1.LiveHeuristicBounds;
import gg.modl.proto.modl.v1.LiveHeuristicLimits;
import gg.modl.proto.modl.v1.LiveModerationSettingsEnvelope;
import gg.modl.proto.modl.v1.LiveOutcomeDefaults;
import gg.modl.proto.modl.v1.LiveOutcomeRule;
import gg.modl.proto.modl.v1.LiveOutcomeSettings;
import gg.modl.proto.modl.v1.LiveRaidSettings;
import gg.modl.proto.modl.v1.LiveScreenSettings;
import gg.modl.proto.modl.v1.LiveScreenThreshold;
import gg.modl.proto.modl.v1.LiveVoiceSettings;
import gg.modl.proto.modl.v1.LiveWatchedCriteria;
import gg.modl.proto.modl.v1.UpdateLiveModerationSettingsRequest;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

final class LiveModerationProtoMapper {
    private static final LiveHeuristicLimits HEURISTIC_LIMITS = heuristicLimits();

    private LiveModerationProtoMapper() {
    }

    private static LiveHeuristicLimits heuristicLimits() {
        LiveHeuristicLimits.Builder limits = LiveHeuristicLimits.newBuilder();
        for (Heuristic heuristic : Heuristic.values()) {
            boundsField(heuristic).accept(limits, boundsOf(heuristic));
        }
        return limits.build();
    }

    private static BiConsumer<LiveHeuristicLimits.Builder, LiveHeuristicBounds> boundsField(Heuristic heuristic) {
        return switch (heuristic) {
            case MESSAGE_RATE -> LiveHeuristicLimits.Builder::setMessageRate;
            case REPETITION -> LiveHeuristicLimits.Builder::setRepetition;
            case SIMILARITY -> LiveHeuristicLimits.Builder::setSimilarity;
            case CAPS -> LiveHeuristicLimits.Builder::setCaps;
            case LINKS -> LiveHeuristicLimits.Builder::setLinks;
            case IP_ADDRESSES -> LiveHeuristicLimits.Builder::setIpAddresses;
            case NEW_ACCOUNTS -> LiveHeuristicLimits.Builder::setNewAccounts;
        };
    }

    private static LiveHeuristicBounds boundsOf(Heuristic heuristic) {
        LiveHeuristicBounds.Builder bounds = LiveHeuristicBounds.newBuilder();
        if (heuristic.threshold().isUsed()) {
            bounds.setThreshold(toProto(heuristic.threshold()));
        }
        if (heuristic.windowSeconds().isUsed()) {
            bounds.setWindowSeconds(toProto(heuristic.windowSeconds()));
        }
        return bounds.build();
    }

    private static LiveBounds toProto(Heuristic.Bounds bounds) {
        return LiveBounds.newBuilder().setMin(bounds.min()).setMax(bounds.max()).build();
    }

    static LiveModerationSettingsEnvelope toEnvelope(VersionedSettings<LiveModerationSettings> versioned, String rulesRevision,
                                                     String fingerprint, ModelReadiness models, VoiceReadiness voice) {
        LiveModerationSettings settings = versioned.data();
        LiveModerationSettingsEnvelope.Builder envelope = LiveModerationSettingsEnvelope.newBuilder()
            .setData(gg.modl.proto.modl.v1.LiveModerationSettings.newBuilder()
                .setChatMode(LiveModerationProtos.toProto(settings.chatMode()))
                .setVoiceMode(LiveModerationProtos.toProto(settings.voiceMode()))
                .setRules(LiveRulesProtos.toProto(settings.rules()))
                .setScreen(toProto(settings.screen(), models.screeningKind()))
                .setEscalation(toProto(settings.escalation()))
                .setOutcomes(toProto(settings.outcomes()))
                .setRaid(toProto(settings.raid()))
                .setVoice(toProto(settings.voice())))
            .setMeta(SettingsMetaMapper.toSettingsMeta(versioned))
            .setRulesRevision(rulesRevision)
            .setCalibrationFingerprint(fingerprint)
            .setScreeningKind(ScreeningKindProtos.toProto(models.screeningKind()))
            .setScreeningAcknowledgementMissing(models.screeningAcknowledgementMissing())
            .setEscalationReady(models.escalationReady())
            .setOutcomeDefaults(LiveOutcomeDefaults.newBuilder()
                .setMuteMinutes(LiveOutcomePolicy.OutcomeRule.DEFAULT_MINUTES)
                .setTicketWithoutEscalation(LiveOutcomePolicy.DEFAULT_TICKET_WITHOUT_ESCALATION))
            .setHeuristicLimits(HEURISTIC_LIMITS)
            .setVoiceTranscriptionReady(voice.transcriptionReady())
            .setVoiceEveryoneAllowed(voice.everyoneAllowed())
            .addAllAcknowledgements(AcknowledgementProtoMapper.toProto(voice.acknowledgements()))
            .addAllAcknowledgementRequirements(AcknowledgementProtoMapper.requirements(Set.of(AcknowledgementKind.LIVE_TRANSCRIPTION)));
        Long chosen = settings.choiceMadeAt();
        if (chosen != null) {
            envelope.setChoiceMadeAt(toTimestamp(Instant.ofEpochMilli(chosen)));
        }
        return envelope.build();
    }

    static LiveModerationSettingsChange fromProto(UpdateLiveModerationSettingsRequest request) {
        LiveModerationSettingsChange.LiveModerationSettingsChangeBuilder change = LiveModerationSettingsChange.builder();
        if (request.hasChatMode()) {
            change.chatMode(LiveModerationProtos.fromProto(request.getChatMode()));
        }
        if (request.hasVoiceMode()) {
            change.voiceMode(LiveModerationProtos.fromProto(request.getVoiceMode()));
        }
        if (request.hasRules()) {
            change.rules(LiveRulesProtos.fromProto(request.getRules()));
        }
        if (request.hasScreen()) {
            change.screen(fromProto(request.getScreen()));
        }
        if (request.hasEscalation()) {
            change.escalation(fromProto(request.getEscalation()));
        }
        if (request.hasOutcomes()) {
            change.outcomes(fromProto(request.getOutcomes()));
        }
        if (request.hasRaid()) {
            change.raid(fromProto(request.getRaid()));
        }
        if (request.hasVoice()) {
            change.voice(fromProto(request.getVoice()));
        }
        return change.build();
    }

    private static LiveScreenSettings toProto(LiveScreenPolicy screen, ScreeningKind screeningKind) {
        LiveScreenSettings.Builder builder = LiveScreenSettings.newBuilder().setWindowSeconds(screen.windowSeconds());
        ScreeningCatalog.categories(screeningKind).forEach(category -> builder.addThresholds(
            LiveScreenThreshold.newBuilder().setCategory(category).setScore(screen.thresholdFor(category))));
        return builder.build();
    }

    private static LiveScreenPolicy fromProto(LiveScreenSettings screen) {
        Map<String, Double> thresholds = new LinkedHashMap<>();
        for (LiveScreenThreshold threshold : screen.getThresholdsList()) {
            if (thresholds.put(threshold.getCategory(), threshold.getScore()) != null) {
                throw new ValidationException("Each screening category can have only one threshold");
            }
        }
        return new LiveScreenPolicy(thresholds, screen.getWindowSeconds());
    }

    private static LiveEscalationSettings toProto(LiveEscalationPolicy escalation) {
        LiveUsageLimits limits = escalation.limits();
        return LiveEscalationSettings.newBuilder()
            .setEnabled(escalation.enabled())
            .setLimits(gg.modl.proto.modl.v1.LiveUsageLimits.newBuilder()
                .setCallsPerHour(limits.callsPerHour())
                .setCallsPerDay(limits.callsPerDay())
                .setTokensPerDay(limits.tokensPerDay())
                .setConcurrentCalls(limits.concurrentCalls())
                .setPlayerCooldownSeconds(limits.playerCooldownSeconds()))
            .setContextLines(escalation.contextLines())
            .setContextSeconds(escalation.contextSeconds())
            .build();
    }

    private static LiveEscalationPolicy fromProto(LiveEscalationSettings escalation) {
        gg.modl.proto.modl.v1.LiveUsageLimits limits = escalation.getLimits();
        return new LiveEscalationPolicy(escalation.getEnabled(), new LiveUsageLimits(limits.getCallsPerHour(), limits.getCallsPerDay(),
            limits.getTokensPerDay(), limits.getConcurrentCalls(), limits.getPlayerCooldownSeconds()), escalation.getContextLines(),
            escalation.getContextSeconds());
    }

    private static LiveOutcomeSettings toProto(LiveOutcomePolicy outcomes) {
        LiveOutcomeSettings.Builder builder = LiveOutcomeSettings.newBuilder()
            .setAutomodTicketsPerDay(outcomes.automodTicketsPerDay())
            .setAutomodWebhook(outcomes.automodWebhook());
        Double bar = outcomes.ticketWithoutEscalation();
        if (bar != null) {
            builder.setTicketWithoutEscalation(bar);
        }
        for (LiveOutcomePolicy.OutcomeRule rule : outcomes.rules()) {
            LiveOutcomeRule.Builder proto = LiveOutcomeRule.newBuilder()
                .setOutcomeTarget(rule.outcomeTarget())
                .setMode(rule.mode() == LiveOutcomeMode.ACT ? gg.modl.proto.modl.v1.LiveOutcomeMode.LIVE_OUTCOME_MODE_ACT
                    : gg.modl.proto.modl.v1.LiveOutcomeMode.LIVE_OUTCOME_MODE_FLAG);
            Integer minutes = rule.maxMinutes();
            if (minutes != null) {
                proto.setMaxMinutes(minutes);
            }
            builder.addRules(proto);
        }
        for (LiveAlertKind kind : LiveAlertKind.values()) {
            builder.addAlerts(LiveAlertRule.newBuilder().setKind(toProto(kind)).setEnabled(outcomes.alerts().contains(kind)));
        }
        return builder.build();
    }

    private static LiveOutcomePolicy fromProto(LiveOutcomeSettings outcomes) {
        Set<LiveAlertKind> alerts = EnumSet.noneOf(LiveAlertKind.class);
        for (LiveAlertRule alert : outcomes.getAlertsList()) {
            if (alert.getEnabled()) {
                alerts.add(fromProto(alert.getKind()));
            }
        }
        return new LiveOutcomePolicy(outcomes.getRulesList().stream().map(LiveModerationProtoMapper::fromProto).toList(), alerts,
            outcomes.getAutomodTicketsPerDay(), outcomes.hasTicketWithoutEscalation() ? outcomes.getTicketWithoutEscalation() : null,
            outcomes.getAutomodWebhook());
    }

    private static LiveOutcomePolicy.OutcomeRule fromProto(LiveOutcomeRule rule) {
        LiveOutcomeMode mode = switch (rule.getMode()) {
            case LIVE_OUTCOME_MODE_FLAG -> LiveOutcomeMode.FLAG;
            case LIVE_OUTCOME_MODE_ACT -> LiveOutcomeMode.ACT;
            case LIVE_OUTCOME_MODE_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose an outcome mode");
        };
        return new LiveOutcomePolicy.OutcomeRule(rule.getOutcomeTarget(), mode, rule.hasMaxMinutes() ? rule.getMaxMinutes() : null);
    }

    private static gg.modl.proto.modl.v1.LiveAlertKind toProto(LiveAlertKind kind) {
        return switch (kind) {
            case SELF_HARM -> gg.modl.proto.modl.v1.LiveAlertKind.LIVE_ALERT_KIND_SELF_HARM;
            case THREATS -> gg.modl.proto.modl.v1.LiveAlertKind.LIVE_ALERT_KIND_THREATS;
        };
    }

    private static LiveAlertKind fromProto(gg.modl.proto.modl.v1.LiveAlertKind kind) {
        return switch (kind) {
            case LIVE_ALERT_KIND_SELF_HARM -> LiveAlertKind.SELF_HARM;
            case LIVE_ALERT_KIND_THREATS -> LiveAlertKind.THREATS;
            case LIVE_ALERT_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Choose an alert kind");
        };
    }

    private static LiveRaidSettings toProto(LiveRaidPolicy raid) {
        return LiveRaidSettings.newBuilder()
            .setFlaggedSharePercent(raid.flaggedSharePercent())
            .setFlaggedFloorPlayers(raid.flaggedFloorPlayers())
            .setFlaggedWindowSeconds(raid.flaggedWindowSeconds())
            .setRepeatMinCharacters(raid.repeatMinCharacters())
            .setRepeatPlayers(raid.repeatPlayers())
            .setRepeatWindowSeconds(raid.repeatWindowSeconds())
            .build();
    }

    private static LiveRaidPolicy fromProto(LiveRaidSettings raid) {
        return new LiveRaidPolicy(raid.getFlaggedSharePercent(), raid.getFlaggedFloorPlayers(), raid.getFlaggedWindowSeconds(),
            raid.getRepeatMinCharacters(), raid.getRepeatPlayers(), raid.getRepeatWindowSeconds());
    }

    private static LiveVoiceSettings toProto(LiveVoicePolicy voice) {
        LiveVoicePolicy.WatchedCriteria watched = voice.watched();
        return LiveVoiceSettings.newBuilder()
            .setScope(LiveModerationProtos.toProto(voice.scope()))
            .setWatched(LiveWatchedCriteria.newBuilder()
                .setStaffList(watched.staffList())
                .setLiveTextFlags(watched.liveTextFlags())
                .setRepeatedReports(watched.repeatedReports())
                .setRecentMutes(watched.recentMutes())
                .setNewAccounts(watched.newAccounts()))
            .build();
    }

    private static LiveVoicePolicy fromProto(LiveVoiceSettings voice) {
        LiveWatchedCriteria watched = voice.getWatched();
        return new LiveVoicePolicy(LiveModerationProtos.fromProto(voice.getScope()), new LiveVoicePolicy.WatchedCriteria(
            watched.getStaffList(), watched.getLiveTextFlags(), watched.getRepeatedReports(), watched.getRecentMutes(),
            watched.getNewAccounts()));
    }

    record ModelReadiness(ScreeningKind screeningKind, boolean screeningAcknowledgementMissing, boolean escalationReady) {
    }

    record VoiceReadiness(boolean transcriptionReady, boolean everyoneAllowed, ProcessingAcknowledgements acknowledgements) {
    }
}
