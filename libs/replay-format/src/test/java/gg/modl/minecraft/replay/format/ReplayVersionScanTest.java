package gg.modl.minecraft.replay.format;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;

import static gg.modl.minecraft.replay.format.LegacyReplayFiles.payload;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReplayVersionScanTest {
    @ParameterizedTest
    @ValueSource(strings = {"/fixtures/v5/latest.modlreplay", "/fixtures/v5/1.21.modlreplay", "/fixtures/v5/legacy.modlreplay"})
    void aFramedReplayIsVersionFive(String fixture) throws IOException {
        assertEquals(ReplayFileFormat.FORMAT_VERSION, ReplayVersionScan.scan(resource(fixture)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/fixtures/v4/golden.modlreplay", "/fixtures/v4/minimal.modlreplay"})
    void aLegacyReplayReportsItsOwnVersion(String fixture) throws IOException {
        int version = ReplayVersionScan.scan(resource(fixture));

        assertEquals(1, version);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void everyLegacyVersionIsReadRawOrGzipped(int version) throws IOException {
        LegacyReplayFiles file = LegacyReplayFiles.withBlocks(version, new int[][]{{0, 64, 0, 1}})
                .record(LegacyReplayFiles.REMOVE_ENTITY, payload().i32(7));

        assertEquals(version, scan(file.bytes()));
        assertEquals(version, scan(file.gzipped()));
    }

    @Test
    void aLegacyPaletteStaysCompactOrIsRefused() throws IOException {
        assertNull(problem(blockIds(ReplayLimits.MAX_COMPACT_STATE)));
        assertEquals("too many block states", problem(blockIds(ReplayLimits.MAX_COMPACT_STATE + 1)));
    }

    @Test
    void anUnknownRecordWithoutALengthEndsTheReplayButNotTheSizeCheck() throws IOException {
        byte[] stopped = LegacyReplayFiles.empty(3).u8(0x7f).i32(0).raw(new byte[16]).bytes();
        assertEquals(3, scan(stopped));

        byte[] oversized = LegacyReplayFiles.empty(3).u8(0x7f).i32(0).raw(new byte[(int) ReplayLimits.MAX_COMPRESSED_BYTES]).bytes();
        assertEquals("Replay exceeds the compressed size limit of " + ReplayLimits.MAX_COMPRESSED_BYTES + " bytes", problem(oversized));
    }

    @Test
    void aGzippedReplayWithDataAfterItsMemberIsRefused() throws IOException {
        byte[] valid = LegacyReplayFiles.empty(4).gzipped();
        byte[] trailing = new byte[valid.length + 1];
        System.arraycopy(valid, 0, trailing, 0, valid.length);

        assertNotNull(problem(trailing));
    }

    @Test
    void aStorageFailureIsNotAFormatProblem() {
        IOException failure = assertThrows(IOException.class, () -> ReplayVersionScan.scan(new FailingStorage()));
        assertEquals("storage unavailable", failure.getMessage());
    }

    @Test
    void aStorageFailureInsideALegacyReplayIsNotAFormatProblem() {
        InputStream failing = new SequenceInputStream(new ByteArrayInputStream(LegacyReplayFiles.empty(4).bytes()), new FailingStorage());

        IOException failure = assertThrows(IOException.class, () -> ReplayVersionScan.scan(failing));
        assertEquals("storage unavailable", failure.getMessage());
    }

    private static final class FailingStorage extends InputStream {
        @Override
        public int read() throws IOException {
            throw new IOException("storage unavailable");
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            throw new IOException("storage unavailable");
        }
    }

    static String problem(byte[] file) throws IOException {
        try {
            ReplayVersionScan.scan(new ByteArrayInputStream(file));
            return null;
        } catch (ReplayFormatException e) {
            return e.getMessage();
        }
    }

    private static int scan(byte[] file) throws IOException {
        return ReplayVersionScan.scan(new ByteArrayInputStream(file));
    }

    private static byte[] blockIds(int distinct) {
        int[][] blocks = new int[distinct][];
        for (int index = 0; index < distinct; index++) blocks[index] = new int[]{0, 64, 0, index + 1};
        return LegacyReplayFiles.withBlocks(4, blocks).gzipped();
    }

    private static InputStream resource(String name) {
        InputStream stream = ReplayVersionScanTest.class.getResourceAsStream(name);
        assertNotNull(stream, name);
        return stream;
    }
}
