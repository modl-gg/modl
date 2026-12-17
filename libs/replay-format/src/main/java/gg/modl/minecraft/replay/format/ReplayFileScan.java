package gg.modl.minecraft.replay.format;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayWorldSection;

import java.io.IOException;

public final class ReplayFileScan implements ReplayFrameVisitor {
    private static final String MALFORMED_STATES = "malformed section";
    private static final String MALFORMED_BIOMES = "malformed section biomes";
    private static final String MALFORMED_LIGHT = "malformed section light";
    private static final String MALFORMED_REFERENCE = "malformed table reference";

    private final ReplayTables tables = new ReplayTables();
    private final IndexCheck sectionState = index -> {
        if (index != 0) tables.requireBlockState(index);
    };
    private final IndexCheck sectionBiome = tables::requireString;
    private boolean started;
    private boolean ended;
    private int sections;
    private long events;
    private int keyframes;
    private int blockEntities;

    private ReplayFileScan() {
    }

    public static void scan(ReplayFileReader reader) throws IOException {
        ReplayFileScan scan = new ReplayFileScan();
        boolean scanned = true;
        while (scanned) {
            scanned = reader.scanNext(scan);
        }
        scan.finish();
    }

    @Override
    public void visit(CodedInputStream frame) throws IOException {
        if (ended) throw problem("data after the end frame");
        int tag = frame.readTag();
        if (tag == 0 || WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) throw problem("malformed frame");
        int kind = WireFormat.getTagFieldNumber(tag);
        if (!started && kind != ReplayFrame.HEADER_FIELD_NUMBER) throw problem("missing header");
        int outer = frame.pushLimit(frame.readRawVarint32());
        visitBody(kind, frame);
        frame.popLimit(outer);
        if (frame.readTag() != 0) throw problem("malformed frame");
    }

    private void finish() throws ReplayFormatException {
        if (!started) throw problem("empty replay");
        if (!ended) throw problem("missing end frame");
    }

    private void visitBody(int kind, CodedInputStream body) throws IOException {
        switch (kind) {
            case ReplayFrame.HEADER_FIELD_NUMBER:
                header(body);
                break;
            case ReplayFrame.STRINGS_FIELD_NUMBER:
                tables.addStrings(count(body, ReplayStringTable.VALUES_FIELD_NUMBER));
                break;
            case ReplayFrame.BLOCK_PALETTE_FIELD_NUMBER:
                tables.addBlockStates(count(body, ReplayBlockPalette.STATES_FIELD_NUMBER));
                break;
            case ReplayFrame.SECTION_FIELD_NUMBER:
                section(body);
                break;
            case ReplayFrame.BLOCK_ENTITY_FIELD_NUMBER:
                blockEntities = bounded(blockEntities + 1L, ReplayLimits.MAX_BLOCK_ENTITIES, "too many block entities");
                skipAll(body);
                break;
            case ReplayFrame.KEYFRAME_FIELD_NUMBER:
                keyframes = bounded(keyframes + 1L, ReplayLimits.MAX_KEYFRAMES, "too many keyframes");
                references(body, ReplayReferences.KEYFRAME);
                break;
            case ReplayFrame.EVENTS_FIELD_NUMBER:
                eventBatch(body);
                break;
            case ReplayFrame.END_FIELD_NUMBER:
                skipAll(body);
                ended = true;
                break;
            default:
                throw problem("unknown frame");
        }
    }

    private void header(CodedInputStream body) throws IOException {
        if (started) throw problem("second header");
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
        if (version != ReplayFileFormat.FORMAT_VERSION) throw problem("header version mismatch");
    }

    private void eventBatch(CodedInputStream body) throws IOException {
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (WireFormat.getTagFieldNumber(tag) != ReplayEventBatch.EVENTS_FIELD_NUMBER) {
                body.skipField(tag);
                continue;
            }
            if (++events > ReplayLimits.MAX_EVENTS) throw problem("too many events");
            if (WireFormat.getTagWireType(tag) == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                nested(body, ReplayReferences.EVENT);
            } else {
                body.skipField(tag);
            }
        }
    }

    private void references(CodedInputStream body, ReferenceShape shape) throws IOException {
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            int field = WireFormat.getTagFieldNumber(tag);
            if (shape.isString(field)) {
                tables.requireString(referenceIndex(body, tag));
                seen |= ReferenceShape.bit(field);
            } else if (shape.isBlockState(field)) {
                tables.requireBlockState(referenceIndex(body, tag));
                seen |= ReferenceShape.bit(field);
            } else if (shape.hasMessage(field)) {
                if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) throw problem(MALFORMED_REFERENCE);
                nested(body, shape.message(field));
            } else {
                body.skipField(tag);
            }
        }
        requireAbsentReferences(shape, shape.presentWithoutTag() & ~seen);
    }

    private void requireAbsentReferences(ReferenceShape shape, int absent) throws ReplayFormatException {
        for (int field = 1; absent != 0 && field < Integer.SIZE; field++) {
            if ((absent & ReferenceShape.bit(field)) == 0) continue;
            if (shape.isString(field)) tables.requireString(0);
            else tables.requireBlockState(0);
            absent &= ~ReferenceShape.bit(field);
        }
    }

    private void nested(CodedInputStream body, ReferenceShape shape) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        references(body, shape);
        body.popLimit(outer);
    }

    private static int referenceIndex(CodedInputStream body, int tag) throws IOException {
        if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_VARINT) throw problem(MALFORMED_REFERENCE);
        return body.readUInt32();
    }

    private void section(CodedInputStream body) throws IOException {
        sections = bounded(sections + 1L, ReplayLimits.MAX_SECTIONS, "too many sections");
        int blocks = 0;
        int biomes = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case ReplayWorldSection.STATES_FIELD_NUMBER:
                    blocks = sectionIndexes(body, tag, blocks, ReplayLimits.SECTION_STATES, MALFORMED_STATES, sectionState);
                    break;
                case ReplayWorldSection.BIOMES_FIELD_NUMBER:
                    biomes = sectionIndexes(body, tag, biomes, ReplayLimits.BIOME_CELLS, MALFORMED_BIOMES, sectionBiome);
                    break;
                case ReplayWorldSection.SKY_LIGHT_FIELD_NUMBER:
                case ReplayWorldSection.BLOCK_LIGHT_FIELD_NUMBER:
                    light(body, tag);
                    break;
                default:
                    body.skipField(tag);
            }
        }
        requireNoneOrWhole(blocks, ReplayLimits.SECTION_STATES, MALFORMED_STATES);
        requireNoneOrWhole(biomes, ReplayLimits.BIOME_CELLS, MALFORMED_BIOMES);
    }

    private static int sectionIndexes(CodedInputStream body, int tag, int counted, int whole, String problem, IndexCheck check) throws IOException {
        int read;
        int wireType = WireFormat.getTagWireType(tag);
        if (wireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
            read = packedSectionIndexes(body, whole - counted, check);
        } else if (wireType == WireFormat.WIRETYPE_VARINT) {
            check.require(body.readUInt32());
            read = 1;
        } else {
            throw problem(problem);
        }
        return bounded((long) counted + read, whole, problem);
    }

    private static int packedSectionIndexes(CodedInputStream body, int allowed, IndexCheck check) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        int count = 0;
        while (!body.isAtEnd() && count <= allowed) {
            check.require(body.readUInt32());
            count++;
        }
        body.skipRawBytes(body.getBytesUntilLimit());
        body.popLimit(outer);
        return count;
    }

    private static void light(CodedInputStream body, int tag) throws IOException {
        if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) throw problem(MALFORMED_LIGHT);
        int length = body.readRawVarint32();
        requireNoneOrWhole(length, ReplayLimits.SECTION_LIGHT_BYTES, MALFORMED_LIGHT);
        body.skipRawBytes(length);
    }

    private static void requireNoneOrWhole(int count, int whole, String problem) throws ReplayFormatException {
        if (count != 0 && count != whole) throw problem(problem);
    }

    private static int count(CodedInputStream body, int repeatedField) throws IOException {
        int count = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (WireFormat.getTagFieldNumber(tag) == repeatedField) count++;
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
        if (value > limit) throw problem(problem);
        return (int) value;
    }

    private static ReplayFormatException problem(String problem) {
        return new ReplayFormatException(problem);
    }

    private interface IndexCheck {
        void require(int index) throws ReplayFormatException;
    }
}
