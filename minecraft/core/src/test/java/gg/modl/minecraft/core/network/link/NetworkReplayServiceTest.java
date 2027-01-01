package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.replay.ActiveRecording;
import gg.modl.minecraft.core.replay.RecordingOrigin;
import gg.modl.minecraft.core.replay.ReplayCaptureResult;
import gg.modl.minecraft.core.replay.ReplayCaptureStatus;
import gg.modl.minecraft.core.replay.ReplayMemory;
import gg.modl.minecraft.core.replay.ReplayRecordingOutcome;
import gg.modl.minecraft.core.replay.ReplayRecordingResult;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayMemoryUse;
import gg.modl.proto.modl.v1.ReplayRecordingOrigin;
import gg.modl.proto.modl.v1.ReplayRecordingState;
import gg.modl.proto.modl.v1.ReplayRequestAction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkReplayServiceTest {
    private final UUID target = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform().onServer(target, "lobby");
    private final NetworkRoster roster = new NetworkRoster();
    private final List<RealtimeEnvelope> sent = new ArrayList<>();
    private final AtomicLong now = new AtomicLong();
    private boolean replaysEnabled = true;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final NetworkReplayService replays = new NetworkReplayService(platform, roster, envelope -> sent.add(envelope),
            () -> replaysEnabled, scheduler, now::get, new RecordingPluginLogger());

    @AfterEach
    void stop() {
        scheduler.shutdownNow();
    }

    @Test
    void aCaptureIsAddressedToThePlayersServerAndCompletesFromTheResult() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        CompletableFuture<ReplayCaptureResult> capture = replays.captureReplayResult(target, "Steve");

        assertEquals("lobby", sent.get(0).getReplayCaptureRequest().getExpectedServer());
        replays.onResult(gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder()
                .setRequestId(sent.get(0).getReplayCaptureRequest().getRequestId())
                .setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK).setReplayId("replay-1").build());

        assertEquals("replay-1", capture.join().getReplayId());
    }

    @Test
    void aFinishedCaptureCancelsItsTimeout() {
        ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
        timeouts.setRemoveOnCancelPolicy(true);
        try {
            NetworkReplayService service = new NetworkReplayService(platform, roster, envelope -> sent.add(envelope),
                    () -> true, timeouts, now::get, new RecordingPluginLogger());
            roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));
            assertFalse(service.captureReplayResult(target, "Steve").isDone());
            assertEquals(1, timeouts.getQueue().size());

            service.onResult(gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder()
                    .setRequestId(sent.get(0).getReplayCaptureRequest().getRequestId())
                    .setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK).build());

            assertTrue(timeouts.getQueue().isEmpty());
        } finally {
            timeouts.shutdownNow();
        }
    }

    @Test
    void aSecondCaptureOfTheSamePlayerSharesThePendingOne() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        CompletableFuture<ReplayCaptureResult> first = replays.captureReplayResult(target, "Steve");

        assertSame(first, replays.captureReplayResult(target, "Steve"));
        assertEquals(1, sent.size());
    }

    @Test
    void withoutAMemberOnThatServerNothingIsSent() {
        roster.replace(NetworkStatWipeExecutorTest.roster("survival"));

        assertEquals(ReplayCaptureStatus.NO_SERVER_CONNECTED, replays.captureReplayResult(target, "Steve").join().getStatus());
        assertFalse(replays.shouldAttemptCapture(target));
        assertTrue(sent.isEmpty());
    }

    @Test
    void aDisconnectEndsPendingCaptures() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));
        CompletableFuture<ReplayCaptureResult> capture = replays.captureReplayResult(target, "Steve");

        replays.disconnected();

        assertEquals(ReplayCaptureStatus.NO_SERVER_CONNECTED, capture.join().getStatus());
    }

    @Test
    void aRecordingRequestNamesItsActionAndReadsTheMembersRecordingState() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        CompletableFuture<ReplayRecordingResult> start = replays.startRecording(target, "Steve");

        ReplayCaptureRequest request = sent.get(0).getReplayCaptureRequest();
        assertEquals(ReplayRequestAction.REPLAY_REQUEST_ACTION_START_RECORDING, request.getAction());
        assertEquals("lobby", request.getExpectedServer());
        replays.onResult(gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder()
                .setRequestId(request.getRequestId())
                .setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK)
                .setRecording(ReplayRecordingState.newBuilder()
                        .setOrigin(ReplayRecordingOrigin.REPLAY_RECORDING_ORIGIN_STAFF).setRecordingMs(1500))
                .setMemory(ReplayMemoryUse.newBuilder().setUsedBytes(10).setLimitBytes(20).setRecordings(1))
                .build());

        ReplayRecordingResult result = start.join();
        assertEquals(ReplayRecordingOutcome.OK, result.getOutcome());
        assertEquals(new ActiveRecording(RecordingOrigin.STAFF, 1500), result.getRecording());
        assertEquals(new ReplayMemory(10, 20, 1), result.getMemory());
    }

    @Test
    void stopAndStatusAreSentAsTheirOwnRequestsEvenForOnePlayer() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        assertFalse(replays.stopRecording(target, "Steve").isDone());
        assertFalse(replays.recordingStatus(target, "Steve").isDone());
        assertFalse(replays.recordingStatus(target, "Steve").isDone());

        assertEquals(3, sent.size());
        assertEquals(ReplayRequestAction.REPLAY_REQUEST_ACTION_STOP_RECORDING, sent.get(0).getReplayCaptureRequest().getAction());
        assertEquals(ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS, sent.get(2).getReplayCaptureRequest().getAction());
    }

    @Test
    void aRecordingRequestWithoutAMemberOrAfterADisconnectAnswersNoServer() {
        roster.replace(NetworkStatWipeExecutorTest.roster("survival"));
        assertEquals(ReplayRecordingOutcome.NO_SERVER_CONNECTED, replays.startRecording(target, "Steve").join().getOutcome());
        assertTrue(sent.isEmpty());

        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));
        CompletableFuture<ReplayRecordingResult> status = replays.recordingStatus(target, "Steve");
        replays.disconnected();

        assertEquals(ReplayRecordingOutcome.NO_SERVER_CONNECTED, status.join().getOutcome());
    }

    @Test
    void aRecordingRequestTimesOutSoonerThanACapture() {
        ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
        try {
            NetworkReplayService service = new NetworkReplayService(platform, roster, envelope -> sent.add(envelope),
                    () -> true, timeouts, now::get, new RecordingPluginLogger());
            roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

            assertFalse(service.startRecording(target, "Steve").isDone());
            assertFalse(service.captureReplayResult(target, "Steve").isDone());

            List<Long> delays = new ArrayList<>();
            for (Runnable queued : timeouts.getQueue()) delays.add(((ScheduledFuture<?>) queued).getDelay(TimeUnit.SECONDS));
            delays.sort(null);
            assertTrue(delays.get(0) <= NetworkReplayService.RECORDING_TIMEOUT_SECONDS, delays.toString());
            assertTrue(delays.get(1) > NetworkReplayService.RECORDING_TIMEOUT_SECONDS, delays.toString());
        } finally {
            timeouts.shutdownNow();
        }
    }

    @Test
    void aRequestAfterTheLinkStoppedAnswersNoServerAndLeavesNothingPending() {
        ScheduledExecutorService stopped = Executors.newSingleThreadScheduledExecutor();
        stopped.shutdownNow();
        NetworkReplayService service = new NetworkReplayService(platform, roster, envelope -> sent.add(envelope),
                () -> true, stopped, now::get, new RecordingPluginLogger());
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        assertEquals(ReplayCaptureStatus.NO_SERVER_CONNECTED, service.captureReplayResult(target, "Steve").join().getStatus());
        assertEquals(ReplayCaptureStatus.NO_SERVER_CONNECTED, service.captureReplayResult(target, "Steve").join().getStatus());
        assertEquals(ReplayRecordingOutcome.NO_SERVER_CONNECTED, service.recordingStatus(target, "Steve").join().getOutcome());
        assertTrue(sent.isEmpty());
    }

    @Test
    void aReplayIsOfferedOnlyWhileTheMemberRecordsThePlayer() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        CompletableFuture<Boolean> recorded = replays.offersCapture(target, "Steve");
        assertFalse(recorded.isDone());
        ReplayCaptureRequest asked = sent.get(0).getReplayCaptureRequest();
        assertEquals(ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS, asked.getAction());
        assertEquals("Steve", asked.getTargetName());
        replays.onResult(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK).toBuilder().setRequestId(asked.getRequestId())
                .setRecording(ReplayRecordingState.newBuilder()
                        .setOrigin(ReplayRecordingOrigin.REPLAY_RECORDING_ORIGIN_AUTO_RECORD).setRecordingMs(1500)).build());
        now.addAndGet(CaptureOffers.KEEP_MS);
        CompletableFuture<Boolean> notRecorded = replays.offersCapture(target, "Steve");
        replays.onResult(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_ACTIVE_RECORDING).toBuilder()
                .setRequestId(sent.get(1).getReplayCaptureRequest().getRequestId()).build());

        assertTrue(recorded.join());
        assertFalse(notRecorded.join());
    }

    @Test
    void askingAgainSoonSharesTheAnswerUntilThePlayerSwitchesServers() {
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby", "survival"));
        CompletableFuture<Boolean> first = replays.offersCapture(target, "Steve");
        CompletableFuture<Boolean> second = replays.offersCapture(target, "Steve");
        replays.onResult(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_ACTIVE_RECORDING).toBuilder()
                .setRequestId(sent.get(0).getReplayCaptureRequest().getRequestId()).build());

        assertFalse(first.join());
        assertFalse(second.join());
        assertFalse(replays.offersCapture(target, "Steve").join());
        assertEquals(1, sent.size());

        platform.onServer(target, "survival");
        assertFalse(replays.offersCapture(target, "Steve").isDone());
        assertEquals(2, sent.size());
    }

    @Test
    void aReplayIsNotOfferedWhileReplaysAreOffOrTheServerIsNotLinked() {
        assertFalse(replays.offersCapture(target, "Steve").join());

        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));
        replaysEnabled = false;
        assertFalse(replays.offersCapture(target, "Steve").join());

        assertTrue(sent.isEmpty());
    }

    @Test
    void aReplayIsNotOfferedWhenTheMemberDoesNotAnswerInTime() {
        ManualScheduledExecutor timeouts = new ManualScheduledExecutor();
        NetworkReplayService service = new NetworkReplayService(platform, roster, envelope -> sent.add(envelope),
                () -> true, timeouts, now::get, new RecordingPluginLogger());
        roster.replace(NetworkStatWipeExecutorTest.roster("lobby"));

        CompletableFuture<Boolean> offer = service.offersCapture(target, "Steve");
        timeouts.advance(TimeUnit.SECONDS.toMillis(NetworkReplayService.OFFER_TIMEOUT_SECONDS) - 1);
        assertFalse(offer.isDone());
        timeouts.advance(1);

        assertFalse(offer.join());
    }

    @Test
    void hubOutcomesMapOntoTheCaptureStatuses() {
        assertEquals(ReplayCaptureStatus.NOT_LOCAL, NetworkReplayService.resultOf(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NOT_HOSTED)).getStatus());
        assertEquals(ReplayCaptureStatus.NO_SERVER_CONNECTED,
                NetworkReplayService.resultOf(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED)).getStatus());
        assertEquals(ReplayCaptureStatus.ERROR, NetworkReplayService.resultOf(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT)).getStatus());
        assertEquals(ReplayCaptureStatus.ERROR, NetworkReplayService.resultOf(result(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK)).getStatus());
    }

    private static gg.modl.proto.modl.v1.ReplayCaptureResult result(ReplayCaptureOutcome outcome) {
        return gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder().setRequestId("r").setOutcome(outcome).build();
    }
}
