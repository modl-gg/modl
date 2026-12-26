package gg.modl.minecraft.replay.recording;

import com.google.protobuf.CodedOutputStream;
import gg.modl.minecraft.replay.format.ReplayFileWriter;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.minecraft.replay.format.ReplayWorld;
import gg.modl.minecraft.replay.recording.ReplayTooLargeException.Overflow;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayWorldSection;

import java.io.Closeable;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;

final class BoundedReplayWriter implements Closeable {
    private final ReplayBounds bounds;
    private final CountingOutputStream counted;
    private final ReplayFileWriter writer;
    private long uncompressedBytes;
    private long events;
    private int sections;
    private int keyframes;
    private int snapshotEntries;
    private int blockStates;
    private int strings;
    private int blockEntities;
    private long worldBytes;

    BoundedReplayWriter(OutputStream target, ReplayBounds bounds) throws IOException {
        this.bounds = bounds;
        this.counted = new CountingOutputStream(target);
        this.writer = new ReplayFileWriter(counted);
    }

    ReplayBounds bounds() {
        return bounds;
    }

    void write(ReplayFrame frame) throws IOException {
        account(frame);
        writer.write(frame);
        checkFileSize();
    }

    void end(ReplayEnd end) throws IOException {
        account(ReplayFrame.newBuilder().setEnd(end).build());
        writer.end(end);
        checkFileSize();
    }

    private void account(ReplayFrame frame) throws ReplayTooLargeException {
        int size = frame.getSerializedSize();
        check(size <= ReplayLimits.MAX_FRAME_BYTES, "frame size", Overflow.SIZE);
        uncompressedBytes += size + CodedOutputStream.computeUInt32SizeNoTag(size);
        check(uncompressedBytes <= bounds.getUncompressedBytes(), "unpacked size", Overflow.SIZE);
        switch (frame.getFrameCase()) {
            case EVENTS:
                events += frame.getEvents().getEventsCount();
                check(events <= bounds.getEvents(), "events", Overflow.HISTORY);
                for (ReplayEvent event : frame.getEvents().getEventsList()) countSnapshotEntries(entries(event));
                break;
            case SECTION:
                check(++sections <= bounds.getSections(), "sections", Overflow.TERRAIN);
                worldBytes += decodedBytes(frame.getSection());
                check(worldBytes <= bounds.getWorldBytes(), "decoded world size", Overflow.TERRAIN);
                break;
            case KEYFRAME:
                check(++keyframes <= bounds.getKeyframes(), "keyframes", Overflow.HISTORY);
                countSnapshotEntries(entries(frame.getKeyframe()));
                break;
            case BLOCK_PALETTE:
                blockStates += frame.getBlockPalette().getStatesCount();
                check(blockStates <= bounds.getBlockStates(), "block states", Overflow.TERRAIN);
                break;
            case STRINGS:
                strings += frame.getStrings().getValuesCount();
                check(strings <= bounds.getStrings(), "strings", Overflow.SIZE);
                break;
            case BLOCK_ENTITY:
                check(++blockEntities <= bounds.getBlockEntities(), "block entities", Overflow.TERRAIN);
                break;
            default:
                break;
        }
    }

    @Override
    public void close() throws IOException {
        writer.close();
        checkFileSize();
    }

    private void checkFileSize() throws ReplayTooLargeException {
        check(counted.count <= bounds.getCompressedBytes(), "file size", Overflow.SIZE);
    }

    private void countSnapshotEntries(int entries) throws ReplayTooLargeException {
        snapshotEntries += entries;
        check(snapshotEntries <= bounds.getSnapshotEntries(), "snapshot entries", Overflow.HISTORY);
    }

    private static int entries(ReplayKeyframe keyframe) {
        int entries = keyframe.getPlayersCount() + keyframe.getTarget().getInventoryCount();
        for (ReplayEntitySnapshot entity : keyframe.getEntitiesList()) entries += 1 + entries(entity);
        return entries;
    }

    private static int entries(ReplayEntitySnapshot entity) {
        return entity.getEquipmentCount() + entity.getEffectsCount();
    }

    private static int entries(ReplayEvent event) {
        return entries(event.getEntitySpawn().getEntity()) + event.getEntityEquipment().getEquipmentCount()
                + event.getTargetInventory().getSlotsCount();
    }

    private static long decodedBytes(ReplayWorldSection section) {
        int largestState = 0;
        for (int index = 0; index < section.getStatesCount(); index++) largestState = ReplayWorld.largerState(largestState, section.getStates(index));
        return ReplayWorld.sectionBytes(largestState, section.getSkyLight().size(), section.getBlockLight().size(), section.getBiomesCount());
    }

    private static void check(boolean within, String limit, Overflow overflow) throws ReplayTooLargeException {
        if (!within) throw new ReplayTooLargeException(limit, overflow);
    }

    private static final class CountingOutputStream extends FilterOutputStream {
        private long count;

        private CountingOutputStream(OutputStream target) {
            super(target);
        }

        @Override
        public void write(int value) throws IOException {
            out.write(value);
            count++;
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            out.write(bytes, offset, length);
            count += length;
        }
    }
}
