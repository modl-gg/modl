package gg.modl.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import gg.modl.replay.format.ReplayFileFormat;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayRecorderTest {
    private static final long BUDGET_BYTES = 8L * 1024 * 1024;
    private static final DeflaterPool DEFLATERS = new DeflaterPool(1);
    private static final int UNVIEWABLE_HEIGHT = 24;
    private static final RecordingPlacement OVERWORLD = new RecordingPlacement(WorldPackets.OVERWORLD, WorldPackets.OVERWORLD, null, 42);

    @TempDir
    Path output;

    private final UUID target = UUID.randomUUID();
    private ReplayRecorder recorder;

    @BeforeEach
    void create() {
        recorder = recorder(BUDGET_BYTES);
    }

    @AfterEach
    void close() {
        recorder.close();
    }

    private ReplayRecorder recorder(long budgetBytes) {
        return recorder(budgetBytes, new TestOutput(output));
    }

    private static ReplayRecorder recorder(long budgetBytes, ReplayOutput replayOutput) {
        return recorder(ServerVersion.V_1_21_11, budgetBytes, replayOutput);
    }

    static ReplayRecorder recorder(ServerVersion serverVersion, long budgetBytes, ReplayOutput replayOutput) {
        TestPacketEvents.install(serverVersion);
        ReplayRecorder created = new ReplayRecorder(RecorderSettings.builder().windowSeconds(60).radiusBlocks(64)
                .minecraftVersion(serverVersion.getReleaseName()).dataVersion(0).serverSoftware("test").recorderVersion("test").build(),
                TestBudgets.share(budgetBytes), replayOutput, Logger.getAnonymousLogger());
        created.recordEveryPlayer(true);
        return created;
    }

    @Test
    void joiningPlayersAreRecordedFromTheirJoinPacketOnlyWhileEveryPlayerIsRecorded() {
        User joining = user(target, openChannel());
        recorder.recordEveryPlayer(false);

        assertNull(recorder.joining(joining));
        assertFalse(recorder.isRecording(target));

        recorder.recordEveryPlayer(true);
        assertNotNull(recorder.joining(joining));
        assertTrue(recorder.isRecording(target));
    }

    @Test
    void aJoinPacketReachesTheRecordingTheJoinEventAlreadyStarted() {
        assertTrue(startsAutomatically(target, "Steve"));

        assertNotNull(recorder.joining(user(target, openChannel())));
    }

    @Test
    void aRecordingStartedAtTheJoinEventIsPlacedBeforeItsFirstChunk() {
        RecordingSeed seed = recorder.start(target, "Steve", RecordingCause.AUTO_RECORD, OVERWORLD);
        assertNotNull(seed);
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);
        assertEquals(0, recording.currentSegment());

        recording.storeChunk(3, -2, RawPacket.compress(RawPacket.CHUNK_DATA, new byte[512], DEFLATERS), -1,
                recording.currentSegment(), recording.now());
        seed.position(48.5, 65, -31.5, 0, 0, true);

        RecordingSnapshot snapshot = recording.snapshot(recording.now());
        assertEquals(1, snapshot.getChunks().size());
        long key = snapshot.getChunks().keySet().iterator().next();
        assertEquals(0, BlockPositions.chunkSegment(key));
        assertEquals(3, BlockPositions.chunkX(key));
        assertEquals(-2, BlockPositions.chunkZ(key));
        assertNotNull(recording.segment(0));
        assertNull(recording.segment(1));
    }

    @Test
    void aRecordingStartedMidSessionIsPlacedBeforeAnyPacketReachesIt() {
        RecordingSeed seed = recorder.start(target, "Steve", RecordingCause.ANTICHEAT_FLAG, OVERWORLD);
        assertNotNull(seed);
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);
        assertEquals(0, recording.currentSegment());

        recording.storeChunk(3, -2, RawPacket.compress(RawPacket.CHUNK_DATA, new byte[512], DEFLATERS), -1,
                recording.currentSegment(), recording.now());
        seed.position(48.5, 65, -31.5, 0, 0, true);

        RecordingSnapshot snapshot = recording.snapshot(recording.now());
        assertEquals(1, snapshot.getChunks().size());
    }

    @Test
    void onlyServersThatRefreshWithPartialChunksExpectThem() {
        for (ServerVersion version : new ServerVersion[]{ServerVersion.V_1_8_8, ServerVersion.V_1_12_2, ServerVersion.V_1_21_11}) {
            ReplayRecorder refreshed = recorder(version, BUDGET_BYTES, new TestOutput(output));
            refreshed.start(target, "Steve", RecordingCause.ANTICHEAT_FLAG, OVERWORLD);
            Recording recording = refreshed.joining(user(target, openChannel()));
            assertNotNull(recording);

            refreshed.expectRefresh(target, 3, -2);
            refreshed.expectRefresh(UUID.randomUUID(), 3, -2);

            assertEquals(version == ServerVersion.V_1_8_8, recording.takeRefresh(3, -2, 0, recording.now()));
            refreshed.close();
        }
    }

    @Test
    void aJoinEventOfAPlayerAlreadyRecordedStartsNothingNew() {
        assertNotNull(recorder.joining(user(target, openChannel())));

        assertNull(recorder.start(target, "Steve", RecordingCause.AUTO_RECORD, OVERWORLD));
        assertTrue(recorder.isRecording(target));
    }

    @Test
    void aClosedConnectionIsNeverRecordedAtJoin() {
        EmbeddedChannel channel = openChannel();
        channel.close().syncUninterruptibly();

        assertNull(recorder.joining(user(target, channel)));
        assertFalse(recorder.isRecording(target));
    }

    @Test
    void turningRecordEveryPlayerOffEndsEveryAutomaticRecordingButNoOther() {
        UUID staffed = UUID.randomUUID();
        assertTrue(startsAutomatically(target, "Steve"));
        assertNotNull(recorder.start(staffed, "Staffed", RecordingCause.STAFF, OVERWORLD));

        recorder.recordEveryPlayer(false);

        assertFalse(recorder.isRecording(target));
        assertTrue(recorder.isRecording(staffed));
        assertFalse(startsAutomatically(target, "Steve"));
        assertNull(recorder.start(target, "Steve", RecordingCause.AUTO_RECORD, OVERWORLD));
    }

    private static EmbeddedChannel openChannel() {
        return new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    }

    private static User user(UUID uuid, EmbeddedChannel channel) {
        return new User(channel, ConnectionState.PLAY, ClientVersion.V_1_21_11, new UserProfile(uuid, "Joiner"));
    }

    @Test
    void aStaffRecordingStopsOnlyForItsStarter() {
        assertNotNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        assertFalse(recorder.release(target, RecordingCause.AUTO_RECORD));
        assertTrue(recorder.release(target, RecordingCause.STAFF));
        assertFalse(recorder.isRecording(target));
        assertFalse(recorder.status(target).isPresent());
    }

    @Test
    void aFlagKeepsRecordingAfterTheStaffReleasesIt() {
        assertNotNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        assertTrue(recorder.keepForFlag(target));

        assertEquals(RecordingCause.STAFF, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
        assertTrue(recorder.release(target, RecordingCause.STAFF));
        assertTrue(recorder.isRecording(target));
        assertEquals(RecordingCause.ANTICHEAT_FLAG, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
    }

    @Test
    void aFlagKeepsAnAutoRecordingWhenAutoRecordIsTurnedOff() {
        assertTrue(startsAutomatically(target, "Steve"));

        assertTrue(recorder.keepForFlag(target));

        assertEquals(RecordingCause.ANTICHEAT_FLAG, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
        recorder.recordEveryPlayer(false);
        assertTrue(recorder.isRecording(target));
    }

    @Test
    void aStaffRecordOnAnAutoRecordingSurvivesTurningAutoRecordOff() {
        assertTrue(startsAutomatically(target, "Steve"));
        assertNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        recorder.recordEveryPlayer(false);

        assertTrue(recorder.isRecording(target));
        assertEquals(RecordingCause.STAFF, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
    }

    @Test
    void releasingTheStaffHoldKeepsTheAutoRecording() {
        assertTrue(startsAutomatically(target, "Steve"));
        assertNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        assertTrue(recorder.release(target, RecordingCause.STAFF));

        assertTrue(recorder.isRecording(target));
        assertEquals(RecordingCause.AUTO_RECORD, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
    }

    @Test
    void aFlagFindsNothingToKeepOnceTheStaffStopStarted() {
        assertNotNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        assertTrue(recorder.release(target, RecordingCause.STAFF));

        assertFalse(recorder.keepForFlag(target));
        assertNotNull(recorder.start(target, "Steve", RecordingCause.ANTICHEAT_FLAG, OVERWORLD));
    }

    @Test
    void theDisconnectOfAnOlderConnectionLeavesTheNewConnectionRecorded() {
        EmbeddedChannel older = openChannel();
        EmbeddedChannel newer = openChannel();
        assertNotNull(recorder.joining(user(target, older)));
        assertNotNull(recorder.joining(user(target, newer)));

        recorder.disconnected(target, older);
        assertTrue(recorder.isRecording(target));

        recorder.disconnected(target, newer);
        assertFalse(recorder.isRecording(target));
    }

    @Test
    void aRecordingStartedBeforeItsJoinPacketFollowsTheLatestConnection() {
        assertTrue(startsAutomatically(target, "Steve"));
        EmbeddedChannel newer = openChannel();
        assertNotNull(recorder.joining(user(target, newer)));

        recorder.disconnected(target, openChannel());
        assertTrue(recorder.isRecording(target));

        recorder.disconnected(target, newer);
        assertFalse(recorder.isRecording(target));
    }

    @Test
    void aRecordingNotYetSeenOnAnyConnectionStopsOnDisconnect() {
        assertTrue(startsAutomatically(target, "Steve"));

        recorder.disconnected(target, openChannel());

        assertFalse(recorder.isRecording(target));
    }

    @Test
    void aSecondStartJoinsTheFirstAndRaisesItsRank() {
        assertTrue(startsAutomatically(target, "Steve"));

        assertNull(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        assertEquals(RecordingCause.STAFF, recorder.status(target).map(RecordingStatus::getCause).orElse(null));
    }

    @Test
    void theBudgetReportsItsLimitAndTheRecordingsSharingIt() {
        assertTrue(startsAutomatically(target, "Steve"));

        assertEquals(BUDGET_BYTES, recorder.limitBytes());
        assertEquals(1, recorder.activeRecordings());
        assertTrue(recorder.status(target).map(RecordingStatus::getRecordingMillis).orElse(-1L) >= 0);
    }

    @Test
    void newRecordingsAreRefusedOnceTheBudgetCannotGiveEachItsShare() {
        recorder.close();
        recorder = recorder(2 * ReplayRecorder.MIN_RECORDING_BYTES);

        assertTrue(startsAutomatically(UUID.randomUUID(), "One"));
        assertTrue(startsAutomatically(UUID.randomUUID(), "Two"));

        assertFalse(startsAutomatically(UUID.randomUUID(), "Three"));
        assertNull(recorder.start(UUID.randomUUID(), "Four", RecordingCause.AUTO_RECORD, OVERWORLD));
        assertEquals(2, recorder.activeRecordings());
    }

    @Test
    void aCaptureOfAPlayerWhoIsNotRecordedIsRefusedWithAReason() throws Exception {
        ReplayCapture capture = recorder.capture(target, "test").get(5, TimeUnit.SECONDS);

        assertNull(capture.getReplay());
        assertEquals(ReplayCapture.Refusal.NOT_RECORDING, capture.getRefusal());
    }

    @Test
    void aCaptureIsWrittenAndItsReservationIsReleased() throws Exception {
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        long before = recorder.usedBytes();

        ReplayCapture capture = recorder.capture(target, "test").get(10, TimeUnit.SECONDS);

        CapturedReplay replay = capture.getReplay();
        assertNotNull(replay);
        assertNull(capture.getRefusal());
        assertTrue(Files.isRegularFile(replay.getFile().toPath()));
        assertTrue(replay.getFile().getName().endsWith(ReplayFileFormat.FILE_EXTENSION));
        assertEquals(before, recorder.usedBytes());
        assertEquals(0, partialFiles());
    }

    @Test
    void aCaptureThatRunsAfterTheRecordingWasClearedIsRefusedAsNotRecording() throws Exception {
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);
        recording.close();

        ReplayCapture capture = recorder.capture(target, "test").get(10, TimeUnit.SECONDS);

        assertNull(capture.getReplay());
        assertEquals(ReplayCapture.Refusal.NOT_RECORDING, capture.getRefusal());
        assertEquals(0, filesIn());
    }

    @Test
    void aCaptureQueuedBeforeTheStopStillWritesTheRecordedData() throws Exception {
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        recording.serial().execute(() -> {
            blocked.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(blocked.await(5, TimeUnit.SECONDS));

        CompletableFuture<ReplayCapture> queued = recorder.capture(target, "test");
        recorder.stop(target);
        release.countDown();

        ReplayCapture capture = queued.get(10, TimeUnit.SECONDS);
        CapturedReplay replay = capture.getReplay();
        assertNull(capture.getRefusal());
        assertNotNull(replay);
        assertTrue(Files.isRegularFile(replay.getFile().toPath()));
    }

    @Test
    void aCaptureThatWouldFailTheUploadCheckIsRefusedInsteadOfUploaded() throws Exception {
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);
        recording.enterWorld("minecraft:flat", "flat", 0, UNVIEWABLE_HEIGHT, true, null, 42);

        ReplayCapture capture = recorder.capture(target, "test").get(10, TimeUnit.SECONDS);

        assertNull(capture.getReplay());
        assertEquals(ReplayCapture.Refusal.UNUPLOADABLE, capture.getRefusal());
        assertEquals(0, filesIn());
    }

    @Test
    void aCaptureThatTheBudgetCannotHoldIsRefusedWithAReason() throws Exception {
        RecordingSeed seed = recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD);
        seed(seed);
        recorder.retune(60, 64, 1024);

        ReplayCapture capture = recorder.capture(target, "test").get(5, TimeUnit.SECONDS);

        assertNull(capture.getReplay());
        assertEquals(ReplayCapture.Refusal.MEMORY_BUDGET, capture.getRefusal());
        assertEquals(0, filesIn());
    }

    @Test
    void aCaptureBeyondTheTwoWaitingForTheWriterIsRefusedAsBusy() throws Exception {
        recorder.close();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        recorder = recorder(BUDGET_BYTES, new HeldOutput(new TestOutput(output), writing, release));
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        CompletableFuture<ReplayCapture> running = recorder.capture(target, "running");
        assertTrue(writing.await(5, TimeUnit.SECONDS));
        List<CompletableFuture<ReplayCapture>> waiting = new ArrayList<>();
        for (int i = 0; i < ReplayRecorder.MAX_PENDING_CAPTURES; i++) waiting.add(recorder.capture(target, "waiting"));
        ReplayCapture busy = recorder.capture(target, "busy").get(5, TimeUnit.SECONDS);
        release.countDown();

        assertEquals(ReplayCapture.Refusal.WRITER_BUSY, busy.getRefusal());
        assertNotNull(running.get(10, TimeUnit.SECONDS).getReplay());
        for (CompletableFuture<ReplayCapture> capture : waiting) assertNotNull(capture.get(10, TimeUnit.SECONDS).getReplay());
    }

    @Test
    void aStaffRequestOnAnAutoRecordedPlayerKeepsThatRecordingFromBeingDisplaced() {
        recorder.close();
        recorder = recorder(2 * ReplayRecorder.MIN_RECORDING_BYTES);
        UUID requested = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertTrue(startsAutomatically(requested, "Requested"));
        assertTrue(startsAutomatically(other, "Other"));

        assertNull(recorder.start(requested, "Requested", RecordingCause.STAFF, OVERWORLD));
        assertNotNull(recorder.start(UUID.randomUUID(), "Flagged", RecordingCause.ANTICHEAT_FLAG, OVERWORLD));

        assertTrue(recorder.isRecording(requested));
        assertFalse(recorder.isRecording(other));
        assertEquals(RecordingCause.STAFF, recorder.status(requested).map(RecordingStatus::getCause).orElse(null));
    }

    @Test
    void aFlaggedStaffRecordingKeepsItsStaffRank() {
        recorder.close();
        recorder = recorder(2 * ReplayRecorder.MIN_RECORDING_BYTES);
        UUID staffed = UUID.randomUUID();
        UUID flagged = UUID.randomUUID();
        assertNotNull(recorder.start(staffed, "Staffed", RecordingCause.STAFF, OVERWORLD));
        assertNotNull(recorder.start(flagged, "Flagged", RecordingCause.ANTICHEAT_FLAG, OVERWORLD));
        assertTrue(recorder.keepForFlag(staffed));

        assertNotNull(recorder.start(UUID.randomUUID(), "Second staff", RecordingCause.STAFF, OVERWORLD));

        assertTrue(recorder.isRecording(staffed));
        assertFalse(recorder.isRecording(flagged));
    }

    @Test
    void staffAndFlagRecordingsTakeTheSlotOfTheOldestAutoRecording() {
        recorder.close();
        recorder = recorder(2 * ReplayRecorder.MIN_RECORDING_BYTES);
        UUID oldest = UUID.randomUUID();
        UUID newer = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        UUID flagged = UUID.randomUUID();
        assertTrue(startsAutomatically(oldest, "Oldest"));
        assertTrue(startsAutomatically(newer, "Newer"));

        assertFalse(startsAutomatically(UUID.randomUUID(), "Late"));
        assertNotNull(recorder.start(staff, "Staff", RecordingCause.STAFF, OVERWORLD));
        assertFalse(recorder.isRecording(oldest));
        assertTrue(recorder.isRecording(newer));
        assertNotNull(recorder.start(flagged, "Flagged", RecordingCause.ANTICHEAT_FLAG, OVERWORLD));
        assertFalse(recorder.isRecording(newer));
        assertNull(recorder.start(UUID.randomUUID(), "Second flag", RecordingCause.ANTICHEAT_FLAG, OVERWORLD));
        assertNotNull(recorder.start(UUID.randomUUID(), "Second staff", RecordingCause.STAFF, OVERWORLD));
        assertFalse(recorder.isRecording(flagged));
        assertTrue(recorder.isRecording(staff));
    }

    @Test
    void detachingCancelsQueuedWritesAndDeletesTheRunningOne() throws Exception {
        recorder.close();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        recorder = recorder(BUDGET_BYTES, new HeldOutput(new TestOutput(output), writing, release));
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));

        CompletableFuture<ReplayCapture> running = recorder.capture(target, "first");
        assertTrue(writing.await(5, TimeUnit.SECONDS));
        CompletableFuture<ReplayCapture> queued = recorder.capture(target, "second");
        recorder.detach();
        release.countDown();
        recorder.awaitShutdown();

        assertEquals(ReplayCapture.Refusal.STOPPED, running.get(5, TimeUnit.SECONDS).getRefusal());
        assertEquals(ReplayCapture.Refusal.STOPPED, queued.get(5, TimeUnit.SECONDS).getRefusal());
        assertEquals(0, filesIn());
    }

    @Test
    void aCaptureStillQueuedWhenTheShutdownDeadlinePassesReleasesItsMemory() throws Exception {
        recorder.close();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        recorder = recorder(BUDGET_BYTES, new HeldOutput(new TestOutput(output), writing, release));
        seed(recorder.start(target, "Steve", RecordingCause.STAFF, OVERWORLD));
        CompletableFuture<ReplayCapture> running = recorder.capture(target, "first");
        assertTrue(writing.await(5, TimeUnit.SECONDS));
        CompletableFuture<ReplayCapture> queued = recorder.capture(target, "second");

        recorder.detach();
        recorder.awaitShutdown();
        release.countDown();

        assertEquals(ReplayCapture.Refusal.STOPPED, running.get(5, TimeUnit.SECONDS).getRefusal());
        assertEquals(ReplayCapture.Refusal.STOPPED, queued.get(5, TimeUnit.SECONDS).getRefusal());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (recorder.usedBytes() > 0 && System.nanoTime() < deadline) Thread.sleep(10);
        assertEquals(0, recorder.usedBytes());
    }

    @Test
    void anInventoryReadAgainIsRecordedOnlyWhenItChanged() {
        assertTrue(startsAutomatically(target, "Steve"));
        Recording recording = recorder.joining(user(target, openChannel()));
        assertNotNull(recording);

        recorder.inventory(target, Collections.singletonMap(36, stone(1)));
        recorder.inventory(target, Collections.singletonMap(36, stone(1)));
        assertEquals(1, inventoryRecords(recording));

        recorder.inventory(target, Collections.singletonMap(36, stone(2)));
        assertEquals(2, inventoryRecords(recording));

        recording.inventorySent(false, Collections.singletonList(new SlotItem(36, null)), recording.now());
        recorder.inventory(target, Collections.singletonMap(36, stone(2)));
        assertEquals(4, inventoryRecords(recording));
        recorder.inventory(UUID.randomUUID(), Collections.singletonMap(36, stone(1)));
    }

    private static ItemStack stone(int amount) {
        return ItemStack.builder().type(ItemTypes.STONE).amount(amount).build();
    }

    private static long inventoryRecords(Recording recording) {
        return TappedRecording.records(recording).stream().filter(record -> record.startsWith("targetInventory")).count();
    }

    private boolean startsAutomatically(UUID uuid, String name) {
        return recorder.start(uuid, name, RecordingCause.AUTO_RECORD, OVERWORLD) != null;
    }

    private static void seed(RecordingSeed seed) {
        assertNotNull(seed);
        seed.position(0.5, 65, 0.5, 0, 0, true);
    }

    private long filesIn() throws IOException {
        if (!Files.isDirectory(output)) return 0;
        try (Stream<Path> files = Files.list(output)) {
            return files.count();
        }
    }

    private long partialFiles() throws IOException {
        if (!Files.isDirectory(output)) return 0;
        try (Stream<Path> files = Files.list(output)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".partial")).count();
        }
    }

    private static final class HeldOutput implements ReplayOutput {
        private final ReplayOutput delegate;
        private final CountDownLatch writing;
        private final CountDownLatch release;

        private HeldOutput(ReplayOutput delegate, CountDownLatch writing, CountDownLatch release) {
            this.delegate = delegate;
            this.writing = writing;
            this.release = release;
        }

        @Override
        public Path directory() {
            return delegate.directory();
        }

        @Override
        public OutputStream create(Path file) throws IOException {
            OutputStream created = delegate.create(file);
            writing.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return created;
        }
    }
}
