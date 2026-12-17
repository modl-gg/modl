package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import com.github.retrooper.packetevents.protocol.world.chunk.NibbleArray3d;
import com.github.retrooper.packetevents.protocol.world.chunk.TileEntity;
import com.github.retrooper.packetevents.protocol.world.chunk.impl.v_1_18.Chunk_v1_18;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import gg.modl.minecraft.replay.format.ReplayLimits;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.BitSet;
import java.util.HashMap;
import java.util.zip.DataFormatException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MinecraftSectionLayoutTest {
    private static final int MINECRAFT_AXIS = 16;
    private static final int MINECRAFT_BLOCKS = MINECRAFT_AXIS * MINECRAFT_AXIS * MINECRAFT_AXIS;
    private static final int MINECRAFT_NIBBLE_BYTES = MINECRAFT_BLOCKS / 2;
    private static final int LEGACY_BLOCK_BYTES = MINECRAFT_BLOCKS * 2;
    private static final int LEGACY_BIOME_BYTES = MINECRAFT_AXIS * MINECRAFT_AXIS;
    private static final int MODERN_MIN_Y = -64;
    private static final int MODERN_HEIGHT = 384;
    private static final int MODERN_SECTION_Y = 0;

    @Test
    void theReplayLayoutIsMinecraftsSectionLayout() {
        assertEquals(MINECRAFT_AXIS, ReplayLimits.SECTION_BLOCKS_PER_AXIS);
        assertEquals(MINECRAFT_BLOCKS, ReplayLimits.SECTION_STATES);
        assertEquals(MINECRAFT_NIBBLE_BYTES, ReplayLimits.SECTION_LIGHT_BYTES);
        forEachBlock((x, y, z) -> assertEquals(minecraftIndex(x, y, z), ReplayLimits.sectionBlock(x, y, z)));
    }

    @Test
    void aLegacyChunkKeepsEveryBlockAndItsLightAtItsCoordinates() {
        DecodedSection section = LegacyChunkFormat.decodeSingle(legacyChunk()).section(0);

        assertNotNull(section);
        assertKnownSection(section);
    }

    @Test
    void aModernChunkKeepsEveryBlockAndItsLightAtItsCoordinates() throws DataFormatException {
        ServerVersion version = ServerVersion.V_1_21_11;
        TestPacketEvents.install(version);
        WorldSegment segment = new WorldSegment(0, WorldPackets.OVERWORLD, "world", MODERN_MIN_Y, MODERN_HEIGHT, true,
            DimensionTypes.OVERWORLD, 0L);
        try (DeflaterPool deflaters = new DeflaterPool(1); InflaterPool inflaters = new InflaterPool(1)) {
            RawPacket packet = RawPacket.compress(RawPacket.CHUNK_DATA, modernChunk(version.toClientVersion()), deflaters);

            DecodedSection section = new StoredPacketDecoder(version, inflaters)
                .decodeBase(new StoredChunk(packet, -1, 0L), segment).section(MODERN_SECTION_Y);

            assertNotNull(section);
            assertKnownSection(section);
        }
    }

    private static void assertKnownSection(DecodedSection section) {
        byte[] sky = section.getSkyLight();
        byte[] block = section.getBlockLight();
        assertNotNull(sky);
        assertNotNull(block);
        forEachBlock((x, y, z) -> {
            int index = ReplayLimits.sectionBlock(x, y, z);
            assertEquals(stateAt(x, y, z), section.stateAt(index));
            assertEquals(skyAt(x, y, z), nibble(sky, index));
            assertEquals(blockLightAt(x, y, z), nibble(block, index));
        });
    }

    private static int stateAt(int x, int y, int z) {
        return 1 + x + 17 * y + 289 * z;
    }

    private static int skyAt(int x, int y, int z) {
        return (x + 2 * y + 3 * z) & 0xF;
    }

    private static int blockLightAt(int x, int y, int z) {
        return (3 * x + y + 5 * z) & 0xF;
    }

    private static int nibble(byte[] light, int index) {
        return (light[index >> 1] >> ((index & 1) * 4)) & 0xF;
    }

    private static int minecraftIndex(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    private static byte[] legacyChunk() {
        byte[] blocks = new byte[LEGACY_BLOCK_BYTES];
        byte[] blockLight = new byte[MINECRAFT_NIBBLE_BYTES];
        byte[] sky = new byte[MINECRAFT_NIBBLE_BYTES];
        forEachBlock((x, y, z) -> {
            int index = minecraftIndex(x, y, z);
            blocks[index * 2] = (byte) stateAt(x, y, z);
            blocks[index * 2 + 1] = (byte) (stateAt(x, y, z) >> 8);
            setMinecraftNibble(blockLight, index, blockLightAt(x, y, z));
            setMinecraftNibble(sky, index, skyAt(x, y, z));
        });
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.write(blocks, 0, blocks.length);
        data.write(blockLight, 0, blockLight.length);
        data.write(sky, 0, sky.length);
        data.write(new byte[LEGACY_BIOME_BYTES], 0, LEGACY_BIOME_BYTES);
        byte[] body = data.toByteArray();
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        writeInt(packet, 0);
        writeInt(packet, 0);
        packet.write(1);
        packet.write(0);
        packet.write(1);
        int size = body.length;
        while ((size & ~0x7F) != 0) {
            packet.write((size & 0x7F) | 0x80);
            size >>>= 7;
        }
        packet.write(size);
        packet.write(body, 0, body.length);
        return packet.toByteArray();
    }

    private static void setMinecraftNibble(byte[] light, int index, int value) {
        int shift = (index & 1) * 4;
        light[index >> 1] = (byte) ((light[index >> 1] & ~(0xF << shift)) | (value << shift));
    }

    private static byte[] modernChunk(ClientVersion version) {
        Chunk_v1_18[] sections = new Chunk_v1_18[MODERN_HEIGHT >> 4];
        for (int i = 0; i < sections.length; i++) sections[i] = new Chunk_v1_18(version);
        int sectionIndex = MODERN_SECTION_Y - (MODERN_MIN_Y >> 4);
        Chunk_v1_18 known = sections[sectionIndex];
        NibbleArray3d sky = new NibbleArray3d(MINECRAFT_BLOCKS);
        NibbleArray3d blockLight = new NibbleArray3d(MINECRAFT_BLOCKS);
        forEachBlock((x, y, z) -> {
            known.set(version, x, y, z, stateAt(x, y, z));
            sky.set(x, y, z, skyAt(x, y, z));
            blockLight.set(x, y, z, blockLightAt(x, y, z));
        });
        known.setBlockCount(MINECRAFT_BLOCKS);
        Column column = new Column(0, 0, true, (BaseChunk[]) sections, new TileEntity[0], new HashMap<>());
        BitSet mask = new BitSet();
        mask.set(sectionIndex + 1);
        LightData light = new LightData(false, mask, mask, new BitSet(), new BitSet(), 1, 1,
            new byte[][]{sky.getData()}, new byte[][]{blockLight.getData()});
        WrapperPlayServerChunkData wrapper = new WrapperPlayServerChunkData(column, light);
        Object buffer = UnpooledByteBufAllocationHelper.buffer();
        wrapper.buffer = buffer;
        wrapper.write();
        byte[] raw = new byte[ByteBufHelper.readableBytes(buffer)];
        ByteBufHelper.getBytes(buffer, ByteBufHelper.readerIndex(buffer), raw);
        ByteBufHelper.release(buffer);
        return raw;
    }

    private static void forEachBlock(BlockVisitor visitor) {
        for (int y = 0; y < MINECRAFT_AXIS; y++) {
            for (int z = 0; z < MINECRAFT_AXIS; z++) {
                for (int x = 0; x < MINECRAFT_AXIS; x++) {
                    visitor.visit(x, y, z);
                }
            }
        }
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value >>> 24);
        out.write(value >>> 16);
        out.write(value >>> 8);
        out.write(value);
    }

    private interface BlockVisitor {
        void visit(int x, int y, int z);
    }
}
