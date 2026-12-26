package gg.modl.backend.replay.service;

import gg.modl.backend.hostedimport.LegacyReplays;
import gg.modl.minecraft.replay.format.ReplayFileWriter;
import gg.modl.proto.modl.v1.ReplayChat;
import gg.modl.proto.modl.v1.ReplayChatKind;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayWorldTime;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

public final class ReplayFiles {
    private static final int PREFIX_BYTES = 6;
    private static final int FRAMED_VERSION = 5;
    private static final byte LEGACY_CHAT = 0x09;

    private ReplayFiles() {
    }

    public static byte[] minimal() {
        return of(List.of(header(), end()));
    }

    public static byte[] withChat(String text) {
        return of(List.of(header(), ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().setStartMs(100)
            .addEvents(ReplayEvent.newBuilder().setDeltaMs(5).setChat(ReplayChat.newBuilder()
                .setKind(ReplayChatKind.REPLAY_CHAT_KIND_PLAYER).setComponentJson("{\"text\":\"" + text + "\"}")))
            .addEvents(ReplayEvent.newBuilder().setDeltaMs(10).setWorldTime(ReplayWorldTime.newBuilder().setTimeOfDay(6_000)))).build(),
            ReplayFrame.newBuilder().setEnd(ReplayEnd.newBuilder().setDurationMs(200).setEventCount(2)).build()));
    }

    public static byte[] legacyWithChat(int version, String text) {
        byte[] message = text.getBytes(StandardCharsets.UTF_8);
        byte[] header = LegacyReplays.minimal(version);
        int payload = 2 * Long.BYTES + Short.BYTES + message.length;
        ByteBuffer file = ByteBuffer.allocate(header.length + 1 + Integer.BYTES + Short.BYTES + payload);
        file.put(header).put(LEGACY_CHAT).putInt(0);
        if (version >= 4) {
            file.putShort((short) payload);
        }
        file.putLong(1).putLong(2).putShort((short) message.length).put(message);
        return Arrays.copyOf(file.array(), file.position());
    }

    public static String text(byte[] file) {
        if (file[5] < FRAMED_VERSION) {
            return new String(file, StandardCharsets.ISO_8859_1);
        }
        try (InputStream content = new GZIPInputStream(new ByteArrayInputStream(file, PREFIX_BYTES, file.length - PREFIX_BYTES))) {
            return new String(content.readAllBytes(), StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ReplayFrame header() {
        return ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(FRAMED_VERSION).setReplayId("r")).build();
    }

    static ReplayFrame end() {
        return ReplayFrame.newBuilder().setEnd(ReplayEnd.getDefaultInstance()).build();
    }

    static byte[] of(List<ReplayFrame> frames) {
        return of(FRAMED_VERSION, frames);
    }

    static byte[] of(int version, List<ReplayFrame> frames) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ReplayFileWriter writer = ReplayFileWriter.unchecked(out)) {
                for (ReplayFrame frame : frames) writer.write(frame);
            }
            byte[] file = out.toByteArray();
            file[4] = (byte) (version >>> 8);
            file[5] = (byte) version;
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
