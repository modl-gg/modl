package gg.modl.backend.replay.service;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import gg.modl.minecraft.replay.format.ReplayFileFormat;
import gg.modl.minecraft.replay.format.ReplayFileReader;
import gg.modl.minecraft.replay.format.ReplayFormatException;
import gg.modl.minecraft.replay.format.ReplayFrameVisitor;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayWorldSection;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.stereotype.Component;

@Component
public class ReplayFileValidator {
    public ReplayFileCheck check(InputStream file) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(file, ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            FrameScan scan = new FrameScan();
            boolean scanned = true;
            while (scanned) {
                scanned = reader.scanNext(scan);
            }
            scan.finish();
            return ReplayFileCheck.valid(ReplayFileFormat.FORMAT_VERSION);
        } catch (ReplayFormatException e) {
            return ReplayFileCheck.invalid(String.valueOf(e.getMessage()));
        }
    }

    private static final class FrameScan implements ReplayFrameVisitor {
        private static final SectionIndexes SECTION_STATES = new SectionIndexes(ReplayLimits.SECTION_STATES, 1,
            "malformed section", "section block state out of range");
        private static final SectionIndexes SECTION_BIOMES = new SectionIndexes(ReplayLimits.BIOME_CELLS, 0,
            "malformed section biomes", "section biome out of range");
        private static final String MALFORMED_LIGHT = "malformed section light";

        private boolean started;
        private boolean ended;
        private int sections;
        private long events;
        private int keyframes;
        private int strings;
        private int paletteStates;
        private int blockEntities;

        @Override
        public void visit(CodedInputStream frame) throws IOException {
            if (ended) {
                throw problem("data after the end frame");
            }
            int tag = frame.readTag();
            if (tag == 0 || WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                throw problem("malformed frame");
            }
            int kind = WireFormat.getTagFieldNumber(tag);
            if (!started && kind != ReplayFrame.HEADER_FIELD_NUMBER) {
                throw problem("missing header");
            }
            int outer = frame.pushLimit(frame.readRawVarint32());
            visitBody(kind, frame);
            frame.popLimit(outer);
            if (frame.readTag() != 0) {
                throw problem("malformed frame");
            }
        }

        void finish() throws ReplayFormatException {
            if (!started) {
                throw problem("empty replay");
            }
            if (!ended) {
                throw problem("missing end frame");
            }
        }

        private void visitBody(int kind, CodedInputStream body) throws IOException {
            switch (kind) {
                case ReplayFrame.HEADER_FIELD_NUMBER -> header(body);
                case ReplayFrame.STRINGS_FIELD_NUMBER -> strings = bounded(strings
                    + count(body, ReplayStringTable.VALUES_FIELD_NUMBER), ReplayLimits.MAX_STRINGS, "too many strings");
                case ReplayFrame.BLOCK_PALETTE_FIELD_NUMBER -> paletteStates = bounded(paletteStates
                    + count(body, ReplayBlockPalette.STATES_FIELD_NUMBER), ReplayLimits.MAX_BLOCK_STATES, "too many block states");
                case ReplayFrame.SECTION_FIELD_NUMBER -> section(body);
                case ReplayFrame.BLOCK_ENTITY_FIELD_NUMBER -> {
                    blockEntities = bounded(blockEntities + 1, ReplayLimits.MAX_BLOCK_ENTITIES, "too many block entities");
                    skipAll(body);
                }
                case ReplayFrame.KEYFRAME_FIELD_NUMBER -> {
                    keyframes = bounded(keyframes + 1, ReplayLimits.MAX_KEYFRAMES, "too many keyframes");
                    skipAll(body);
                }
                case ReplayFrame.EVENTS_FIELD_NUMBER -> {
                    events += count(body, ReplayEventBatch.EVENTS_FIELD_NUMBER);
                    if (events > ReplayLimits.MAX_EVENTS) {
                        throw problem("too many events");
                    }
                }
                case ReplayFrame.END_FIELD_NUMBER -> {
                    skipAll(body);
                    ended = true;
                }
                default -> throw problem("unknown frame");
            }
        }

        private void header(CodedInputStream body) throws IOException {
            if (started) {
                throw problem("second header");
            }
            started = true;
            int version = 0;
            for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
                if (WireFormat.getTagFieldNumber(tag) == ReplayHeader.FORMAT_VERSION_FIELD_NUMBER
                    && WireFormat.getTagWireType(tag) == WireFormat.WIRETYPE_VARINT) {
                    version = body.readUInt32();
                } else {
                    body.skipField(tag);
                }
            }
            if (version != ReplayFileFormat.FORMAT_VERSION) {
                throw problem("header version mismatch");
            }
        }

        private void section(CodedInputStream body) throws IOException {
            sections = bounded(sections + 1, ReplayLimits.MAX_SECTIONS, "too many sections");
            int blocks = 0;
            int biomes = 0;
            for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
                switch (WireFormat.getTagFieldNumber(tag)) {
                    case ReplayWorldSection.STATES_FIELD_NUMBER -> blocks = indexes(body, tag, blocks, SECTION_STATES, paletteStates);
                    case ReplayWorldSection.BIOMES_FIELD_NUMBER -> biomes = indexes(body, tag, biomes, SECTION_BIOMES, strings);
                    case ReplayWorldSection.SKY_LIGHT_FIELD_NUMBER, ReplayWorldSection.BLOCK_LIGHT_FIELD_NUMBER -> light(body, tag);
                    default -> body.skipField(tag);
                }
            }
            requireNoneOrWhole(blocks, SECTION_STATES.whole(), SECTION_STATES.malformed());
            requireNoneOrWhole(biomes, SECTION_BIOMES.whole(), SECTION_BIOMES.malformed());
        }

        private static void light(CodedInputStream body, int tag) throws IOException {
            if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                throw problem(MALFORMED_LIGHT);
            }
            int length = body.readRawVarint32();
            requireNoneOrWhole(length, ReplayLimits.SECTION_LIGHT_BYTES, MALFORMED_LIGHT);
            body.skipRawBytes(length);
        }

        private static int indexes(CodedInputStream body, int tag, int counted, SectionIndexes field, int tableSize) throws IOException {
            int entries = Math.max(tableSize, field.implicitEntries());
            int read = switch (WireFormat.getTagWireType(tag)) {
                case WireFormat.WIRETYPE_LENGTH_DELIMITED -> packedIndexes(body, field.whole() - counted, entries, field);
                case WireFormat.WIRETYPE_VARINT -> {
                    index(body, entries, field);
                    yield 1;
                }
                default -> throw problem(field.malformed());
            };
            return bounded((long) counted + read, field.whole(), field.malformed());
        }

        private static int packedIndexes(CodedInputStream body, int allowed, int entries, SectionIndexes field) throws IOException {
            int outer = body.pushLimit(body.readRawVarint32());
            int count = 0;
            while (!body.isAtEnd() && count <= allowed) {
                index(body, entries, field);
                count++;
            }
            body.skipRawBytes(body.getBytesUntilLimit());
            body.popLimit(outer);
            return count;
        }

        private static void index(CodedInputStream body, int entries, SectionIndexes field) throws IOException {
            if (Integer.toUnsignedLong(body.readUInt32()) >= entries) {
                throw problem(field.outOfRange());
            }
        }

        private static void requireNoneOrWhole(int count, int whole, String problem) throws ReplayFormatException {
            if (count != 0 && count != whole) {
                throw problem(problem);
            }
        }

        private static int count(CodedInputStream body, int repeatedField) throws IOException {
            int count = 0;
            for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
                if (WireFormat.getTagFieldNumber(tag) == repeatedField) {
                    count++;
                }
                body.skipField(tag);
            }
            return count;
        }

        private static void skipAll(CodedInputStream body) throws IOException {
            for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
                body.skipField(tag);
            }
        }

        private static int bounded(long value, int limit, String problem) throws ReplayFormatException {
            if (value > limit) {
                throw problem(problem);
            }
            return (int) value;
        }

        private static ReplayFormatException problem(String problem) {
            return new ReplayFormatException(problem);
        }

        private record SectionIndexes(int whole, int implicitEntries, String malformed, String outOfRange) {
        }
    }
}
