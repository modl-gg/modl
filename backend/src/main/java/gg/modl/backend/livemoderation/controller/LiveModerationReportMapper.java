package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.livemoderation.LiveModerationReports;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.settings.LiveRulesProtos;
import gg.modl.chat.rules.RuleHit;
import gg.modl.chat.rules.RuleVerdict;
import gg.modl.proto.modl.v1.LiveBreakerState;
import gg.modl.proto.modl.v1.LiveLadderState;
import gg.modl.proto.modl.v1.LiveLane;
import gg.modl.proto.modl.v1.LiveLaneHealth;
import gg.modl.proto.modl.v1.LiveModerationHealthResponse;
import gg.modl.proto.modl.v1.LiveModerationProjectionResponse;
import gg.modl.proto.modl.v1.LiveModerationStatsResponse;
import gg.modl.proto.modl.v1.LiveOutcomeStats;
import gg.modl.proto.modl.v1.LiveRuleHit;
import gg.modl.proto.modl.v1.LiveRuleHitKind;
import gg.modl.proto.modl.v1.LiveRuleTestResponse;
import java.time.Instant;

final class LiveModerationReportMapper {
    private LiveModerationReportMapper() {
    }

    static LiveRuleTestResponse toProto(RuleVerdict verdict) {
        LiveRuleTestResponse.Builder response = LiveRuleTestResponse.newBuilder()
            .setAction(LiveRulesProtos.toProto(verdict.action()))
            .setNormalized(verdict.normalized().words());
        for (RuleHit hit : verdict.hits()) {
            LiveRuleHit.Builder proto = LiveRuleHit.newBuilder()
                .setKind(switch (hit.kind()) {
                    case TERM -> LiveRuleHitKind.LIVE_RULE_HIT_KIND_TERM;
                    case REGEX -> LiveRuleHitKind.LIVE_RULE_HIT_KIND_REGEX;
                    case HEURISTIC -> LiveRuleHitKind.LIVE_RULE_HIT_KIND_HEURISTIC;
                })
                .setRuleId(hit.ruleId())
                .setAction(LiveRulesProtos.toProto(hit.action()));
            String target = hit.outcomeTarget();
            if (target != null) {
                proto.setOutcomeTarget(target);
            }
            response.addHits(proto);
        }
        return response.build();
    }

    static LiveModerationStatsResponse toProto(LiveModerationReports.OutcomeReport report) {
        LiveModerationStatsResponse.Builder response = LiveModerationStatsResponse.newBuilder()
            .setCalibrationFingerprint(report.fingerprint());
        for (LiveModerationReports.OutcomeLine line : report.outcomes()) {
            response.addOutcomes(LiveOutcomeStats.newBuilder()
                .setOutcomeTarget(line.readiness().outcomeTarget())
                .setDecided(line.readiness().decided())
                .setAgreed(line.readiness().agreed())
                .setAgreementLowerBound(line.readiness().lowerBound())
                .setReady(line.readiness().ready())
                .setPendingFlags(line.pendingFlags()));
        }
        return response.build();
    }

    static LiveModerationHealthResponse toProto(LiveModerationReports.Health health, Instant now) {
        return LiveModerationHealthResponse.newBuilder()
            .setScreenedShare(health.screenedShare())
            .setDroppedLinesLastHour(health.droppedLinesLastHour())
            .setLadder(toProto(health.ladder()))
            .addLanes(toProto(LiveLane.LIVE_LANE_LIVE_ESCALATION, health.escalationLane(), now))
            .addLanes(toProto(LiveLane.LIVE_LANE_LIVE_TRANSCRIPTION, health.voice().transcriptionLane(), now))
            .setAutomodTicketsToday(health.automodTicketsToday())
            .setChatLoggingAvailable(health.chatLoggingAvailable())
            .setTranscribedShare(health.voice().transcribedShare())
            .setDroppedSegmentsLastHour(health.voice().droppedSegmentsLastHour())
            .setDisruptiveMicrophonesLastHour(health.voice().disruptiveMicrophonesLastHour())
            .setVoiceWatchedOnly(health.voice().watchedOnly())
            .build();
    }

    static LiveModerationProjectionResponse toProto(LiveModerationReports.Projection projection) {
        LiveModerationProjectionResponse.Builder response = LiveModerationProjectionResponse.newBuilder()
            .setEscalationsPerDay(projection.escalationsPerDay())
            .setScreeningLinesPerDay(projection.screeningLinesPerDay())
            .setScreeningTokensPerDay(projection.screeningTokensPerDay())
            .setEscalationTokensPerDay(projection.escalationTokensPerDay())
            .setTranscriptionMinutesPerDay(projection.transcriptionMinutesPerDay())
            .setMeasuredDays(projection.measuredDays());
        Double cost = projection.costPerDay();
        if (cost != null) {
            response.setCostPerDay(cost);
        }
        return response.build();
    }

    private static LiveLaneHealth toProto(LiveLane kind, CapabilityLane.LaneView lane, Instant now) {
        Instant pausedUntil = lane.pausedUntil();
        boolean paused = pausedUntil != null && pausedUntil.isAfter(now);
        LiveLaneHealth.Builder health = LiveLaneHealth.newBuilder()
            .setLane(kind)
            .setBreaker(paused ? LiveBreakerState.LIVE_BREAKER_STATE_OPEN : LiveBreakerState.LIVE_BREAKER_STATE_CLOSED)
            .setConcurrency(lane.concurrencyLimit());
        if (paused) {
            health.setPausedUntil(toTimestamp(pausedUntil));
        }
        return health.build();
    }

    private static LiveLadderState toProto(LadderState state) {
        return switch (state) {
            case NORMAL -> LiveLadderState.LIVE_LADDER_STATE_NORMAL;
            case SEVERE_ONLY -> LiveLadderState.LIVE_LADDER_STATE_SEVERE_ONLY;
            case REPORTS_ONLY -> LiveLadderState.LIVE_LADDER_STATE_REPORTS_ONLY;
            case PAUSED -> LiveLadderState.LIVE_LADDER_STATE_PAUSED;
        };
    }
}
