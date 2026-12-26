package gg.modl.minecraft.replay.format;

import com.google.protobuf.DiscardUnknownFieldsParser;
import com.google.protobuf.Parser;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;

import java.io.BufferedOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.util.zip.GZIPOutputStream;

public final class ReplayPublicCopy {
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final Parser<ReplayFrame> KNOWN_FIELDS = DiscardUnknownFieldsParser.wrap(ReplayFrame.parser());

    private ReplayPublicCopy() {
    }

    public static void write(InputStream source, OutputStream target) throws IOException {
        PushbackInputStream peekable = new PushbackInputStream(new OpenInput(source), ReplayFileFormat.prefixLength());
        ReplayLayout layout = ReplayLayout.peek(peekable);
        OutputStream open = new OpenOutput(target);
        if (layout == ReplayLayout.FRAMED) framed(peekable, open);
        else legacy(peekable, layout == ReplayLayout.GZIPPED_LEGACY, open);
    }

    private static void framed(InputStream source, OutputStream target) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(source, ReplayLimits.MAX_UNCOMPRESSED_BYTES);
             ReplayFileWriter writer = new ReplayFileWriter(target)) {
            int events = 0;
            boolean ended = false;
            for (ReplayFrame frame = reader.next(KNOWN_FIELDS); frame != null; frame = reader.next(KNOWN_FIELDS)) {
                switch (frame.getFrameCase()) {
                    case FRAME_NOT_SET:
                        break;
                    case EVENTS:
                        ReplayEventBatch batch = withoutChat(frame.getEvents());
                        if (batch.getEventsCount() == 0) break;
                        events += batch.getEventsCount();
                        writer.write(ReplayFrame.newBuilder().setEvents(batch).build());
                        break;
                    case END:
                        writer.end(frame.getEnd().toBuilder().setEventCount(events).build());
                        ended = true;
                        break;
                    default:
                        writer.write(frame);
                }
            }
            if (!ended) throw new ReplayFormatException(ReplayFileScan.MISSING_END);
        }
    }

    private static ReplayEventBatch withoutChat(ReplayEventBatch batch) {
        ReplayEventBatch.Builder kept = ReplayEventBatch.newBuilder().setStartMs(batch.getStartMs());
        int droppedMs = 0;
        for (ReplayEvent event : batch.getEventsList()) {
            if (!isPublic(event)) {
                droppedMs += event.getDeltaMs();
                continue;
            }
            kept.addEvents(droppedMs == 0 ? event : event.toBuilder().setDeltaMs(event.getDeltaMs() + droppedMs).build());
            droppedMs = 0;
        }
        return kept.build();
    }

    private static boolean isPublic(ReplayEvent event) {
        return event.getEventCase() != ReplayEvent.EventCase.CHAT && event.getEventCase() != ReplayEvent.EventCase.EVENT_NOT_SET;
    }

    private static void legacy(InputStream source, boolean gzipped, OutputStream target) throws IOException {
        try (OutputStream copy = new BufferedOutputStream(gzipped ? new GZIPOutputStream(target, BUFFER_BYTES) : target, BUFFER_BYTES)) {
            LegacyReplayFile.read(source, gzipped, decoded -> {
                LegacyCopyStream copied = new LegacyCopyStream(decoded, copy);
                return LegacyReplayScan.scan(copied, copied);
            });
        }
    }

    private static final class OpenInput extends FilterInputStream {
        private OpenInput(InputStream source) {
            super(source);
        }

        @Override
        public void close() {
        }
    }

    private static final class OpenOutput extends FilterOutputStream {
        private OpenOutput(OutputStream target) {
            super(target);
        }

        @Override
        public void write(byte[] buffer, int offset, int length) throws IOException {
            out.write(buffer, offset, length);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
