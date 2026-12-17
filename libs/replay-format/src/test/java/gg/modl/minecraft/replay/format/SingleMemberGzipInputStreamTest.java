package gg.modl.minecraft.replay.format;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SingleMemberGzipInputStreamTest {
    private static final int FTEXT = 0x01;
    private static final int FHCRC = 0x02;
    private static final int FEXTRA = 0x04;
    private static final int FNAME = 0x08;
    private static final int FCOMMENT = 0x10;
    private static final byte[] CONTENT = "modl replay content".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @ValueSource(ints = {0, FTEXT, FHCRC, FEXTRA, FNAME, FCOMMENT, FTEXT | FHCRC | FEXTRA | FNAME | FCOMMENT})
    void everyHeaderFieldABrowserAcceptsIsSkipped(int flags) throws IOException {
        assertArrayEquals(CONTENT, inflate(member(flags, false)));
    }

    @Test
    void aWrongHeaderChecksumIsRefused() {
        ReplayFormatException refused = assertThrows(ReplayFormatException.class, () -> inflate(member(FHCRC | FNAME, true)));
        assertEquals("Replay file has a corrupt gzip header", refused.getMessage());
    }

    @ParameterizedTest
    @ValueSource(ints = {0x20, 0x40, 0x80})
    void reservedHeaderFlagsAreRefused(int flag) {
        ReplayFormatException refused = assertThrows(ReplayFormatException.class, () -> inflate(member(flag, false)));
        assertEquals("Replay file uses reserved gzip header flags", refused.getMessage());
    }

    @Test
    void aFramedReplayWithHeaderFieldsPassesTheUploadScan() throws IOException {
        byte[] file = ReplayTestFiles.file();
        byte[] frames;
        try (InputStream gunzipped = new GZIPInputStream(new ByteArrayInputStream(file, ReplayFileFormat.prefixLength(), file.length))) {
            frames = gunzipped.readAllBytes();
        }
        byte[] named = ReplayTestFiles.prefixed(withFlags(gzipBody(frames), FNAME | FHCRC));

        assertNull(ReplayTestFiles.problem(named));
        assertEquals(ReplayFileFormat.FORMAT_VERSION, ReplayVersionScan.scan(new ByteArrayInputStream(named)));
    }

    @Test
    void aLegacyReplayWithHeaderFieldsPassesTheStoredReplayScan() throws IOException {
        byte[] legacy = withFlags(gzipBody(LegacyReplayFiles.empty(4).bytes()), FEXTRA | FNAME | FCOMMENT | FHCRC);

        assertEquals(4, ReplayVersionScan.scan(new ByteArrayInputStream(legacy)));
    }

    private static byte[] inflate(byte[] member) throws IOException {
        try (InputStream inflated = SingleMemberGzipInputStream.open(new ByteArrayInputStream(member), 512)) {
            return inflated.readAllBytes();
        }
    }

    private static byte[] member(int flags, boolean wrongHeaderChecksum) throws IOException {
        return withFlags(gzipBody(CONTENT), flags, wrongHeaderChecksum);
    }

    private static byte[] withFlags(byte[] body, int flags) throws IOException {
        return withFlags(body, flags, false);
    }

    private static byte[] withFlags(byte[] body, int flags, boolean wrongHeaderChecksum) throws IOException {
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        header.write(new byte[]{0x1f, (byte) 0x8b, 8, (byte) flags, 0, 0, 0, 0, 0, (byte) 0xff});
        if ((flags & FEXTRA) != 0) {
            byte[] extra = {'m', 'd', 3, 0, 1, 2, 3};
            littleEndian(header, extra.length, 2);
            header.write(extra);
        }
        if ((flags & FNAME) != 0) header.write("replay.modlreplay\0".getBytes(StandardCharsets.ISO_8859_1));
        if ((flags & FCOMMENT) != 0) header.write("exported\0".getBytes(StandardCharsets.ISO_8859_1));
        if ((flags & FHCRC) != 0) {
            CRC32 checksum = new CRC32();
            checksum.update(header.toByteArray());
            littleEndian(header, (int) checksum.getValue() + (wrongHeaderChecksum ? 1 : 0), 2);
        }
        header.write(body);
        return header.toByteArray();
    }

    private static byte[] gzipBody(byte[] content) throws IOException {
        ByteArrayOutputStream deflated = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try (DeflaterOutputStream out = new DeflaterOutputStream(deflated, deflater)) {
            out.write(content);
        } finally {
            deflater.end();
        }
        CRC32 checksum = new CRC32();
        checksum.update(content);
        littleEndian(deflated, (int) checksum.getValue(), 4);
        littleEndian(deflated, content.length, 4);
        return deflated.toByteArray();
    }

    private static void littleEndian(ByteArrayOutputStream out, int value, int bytes) {
        for (int index = 0; index < bytes; index++) out.write(value >>> (Byte.SIZE * index));
    }
}
