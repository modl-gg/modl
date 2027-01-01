package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.replay.ReplayCaptureResult;
import gg.modl.minecraft.core.replay.ReplayCaptureStatus;
import gg.modl.minecraft.core.replay.ReplayRecordingResult;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayRequestAction;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

public final class NetworkReplayService implements ReplayService {
    static final long CAPTURE_TIMEOUT_SECONDS = 600;
    static final long RECORDING_TIMEOUT_SECONDS = 30;
    static final long OFFER_TIMEOUT_SECONDS = 3;
    private static final gg.modl.proto.modl.v1.ReplayCaptureResult
            NO_MEMBER = answer(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_MEMBER),
            MEMBER_DISCONNECTED = answer(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED),
            TIMED_OUT = answer(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT);

    private final Platform platform;
    private final NetworkRoster roster;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier replaysEnabled;
    private final PluginLogger logger;
    private final PendingRequests<gg.modl.proto.modl.v1.ReplayCaptureResult> requests;
    private final Map<UUID, CompletableFuture<ReplayCaptureResult>> capturesByTarget = new ConcurrentHashMap<>();
    private final CaptureOffers offers;

    NetworkReplayService(Platform platform, NetworkRoster roster, Predicate<RealtimeEnvelope> sender,
                         BooleanSupplier replaysEnabled, ScheduledExecutorService scheduler, LongSupplier clock,
                         PluginLogger logger) {
        this.platform = platform;
        this.roster = roster;
        this.sender = sender;
        this.replaysEnabled = replaysEnabled;
        this.requests = new PendingRequests<>(scheduler);
        this.offers = new CaptureOffers(clock);
        this.logger = logger;
    }

    @Override
    public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
        CompletableFuture<ReplayCaptureResult> created = new CompletableFuture<>();
        CompletableFuture<ReplayCaptureResult> existing = capturesByTarget.putIfAbsent(targetUuid, created);
        if (existing != null) return existing;
        Futures.whenSucceeded(request(targetUuid, targetName, ReplayRequestAction.REPLAY_REQUEST_ACTION_CAPTURE,
                CAPTURE_TIMEOUT_SECONDS), answer -> {
                    capturesByTarget.remove(targetUuid, created);
                    created.complete(resultOf(answer));
                }, logger);
        return created;
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
        return recording(targetUuid, targetName, ReplayRequestAction.REPLAY_REQUEST_ACTION_START_RECORDING);
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
        return recording(targetUuid, targetName, ReplayRequestAction.REPLAY_REQUEST_ACTION_STOP_RECORDING);
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
        return recording(targetUuid, targetName, ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS);
    }

    @Override
    public CompletableFuture<Boolean> offersCapture(UUID playerUuid, String playerName) {
        if (!replaysEnabled.getAsBoolean()) return CompletableFuture.completedFuture(false);
        String server = platform.getPlayerServer(playerUuid);
        if (!roster.isEnforcedOn(server)) return CompletableFuture.completedFuture(false);
        return offers.offer(playerUuid, server, () -> askForOffer(playerUuid, playerName));
    }

    private CompletableFuture<Boolean> askForOffer(UUID playerUuid, String playerName) {
        return request(playerUuid, playerName, ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS, OFFER_TIMEOUT_SECONDS)
                .thenApply(answer -> answer.getOutcome() == ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK && answer.hasRecording());
    }

    @Override
    public ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
        return roster.isEnforcedOn(platform.getPlayerServer(playerUuid))
                ? ReplayCaptureStatus.OK
                : ReplayCaptureStatus.NO_SERVER_CONNECTED;
    }

    void onResult(gg.modl.proto.modl.v1.ReplayCaptureResult result) {
        requests.answer(result.getRequestId(), result);
    }

    void disconnected() {
        requests.failAll(MEMBER_DISCONNECTED);
        offers.clear();
    }

    static ReplayCaptureResult resultOf(gg.modl.proto.modl.v1.ReplayCaptureResult result) {
        switch (result.getOutcome()) {
            case REPLAY_CAPTURE_OUTCOME_OK:
                return ReplayCaptureResult.ok(result.hasReplayId() ? result.getReplayId() : null);
            case REPLAY_CAPTURE_OUTCOME_NO_ACTIVE_RECORDING:
                return ReplayCaptureResult.noActiveRecording();
            case REPLAY_CAPTURE_OUTCOME_NOT_HOSTED:
                return ReplayCaptureResult.notLocal();
            case REPLAY_CAPTURE_OUTCOME_NO_MEMBER:
            case REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED:
                return ReplayCaptureResult.noServerConnected();
            default:
                return ReplayCaptureResult.error();
        }
    }

    private CompletableFuture<ReplayRecordingResult> recording(UUID targetUuid, String targetName, ReplayRequestAction action) {
        return request(targetUuid, targetName, action, RECORDING_TIMEOUT_SECONDS).thenApply(ReplayRecordingProtos::fromResult);
    }

    private CompletableFuture<gg.modl.proto.modl.v1.ReplayCaptureResult> request(UUID targetUuid, String targetName,
                                                                                ReplayRequestAction action,
                                                                                long timeoutSeconds) {
        String server = platform.getPlayerServer(targetUuid);
        if (!roster.isEnforcedOn(server)) return CompletableFuture.completedFuture(NO_MEMBER);
        String requestId = UUID.randomUUID().toString();
        RealtimeEnvelope request = RealtimeEnvelope.newBuilder().setReplayCaptureRequest(ReplayCaptureRequest.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(targetUuid.toString())
                .setTargetName(targetName)
                .setExpectedServer(server)
                .setAction(action)).build();
        return requests.submit(requestId, TimeUnit.SECONDS.toMillis(timeoutSeconds), TIMED_OUT, NO_MEMBER,
                () -> sender.test(request));
    }

    private static gg.modl.proto.modl.v1.ReplayCaptureResult answer(ReplayCaptureOutcome outcome) {
        return gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder().setOutcome(outcome).build();
    }
}
