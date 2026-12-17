package gg.modl.minecraft.replay.format;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

final class SingleMemberGzipInputStream extends InflaterInputStream {
    private static final int FIXED_HEADER_BYTES = 10;
    private static final int GZIP_MAGIC_FIRST = 0x1f;
    private static final int GZIP_MAGIC_SECOND = 0x8b;
    private static final int DEFLATE = 8;
    private static final int FLAGS = 3;
    private static final int FHCRC = 0x02;
    private static final int FEXTRA = 0x04;
    private static final int FNAME = 0x08;
    private static final int FCOMMENT = 0x10;
    private static final int RESERVED_FLAGS = 0xE0;
    private static final int HEADER_CRC_MASK = 0xFFFF;

    private final PushbackInputStream source;
    private final CRC32 checksum = new CRC32();
    private boolean ended;

    private SingleMemberGzipInputStream(PushbackInputStream source, int bufferBytes) {
        super(source, new Inflater(true), bufferBytes);
        this.source = source;
    }

    static SingleMemberGzipInputStream open(InputStream raw, int bufferBytes) throws IOException {
        PushbackInputStream source = new PushbackInputStream(raw, bufferBytes);
        requireHeader(source);
        return new SingleMemberGzipInputStream(source, bufferBytes);
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (ended) return -1;
        int read = super.read(buffer, offset, length);
        if (read == -1) {
            ended = true;
            requireTrailerAndEnd();
            return -1;
        }
        checksum.update(buffer, offset, read);
        return read;
    }

    @Override
    public void close() throws IOException {
        try {
            super.close();
        } finally {
            inf.end();
        }
    }

    private void requireTrailerAndEnd() throws IOException {
        int remaining = inf.getRemaining();
        if (remaining > 0) source.unread(buf, len - remaining, remaining);
        DataInputStream trailer = new DataInputStream(source);
        long storedChecksum = Integer.toUnsignedLong(Integer.reverseBytes(trailer.readInt()));
        long storedSize = Integer.toUnsignedLong(Integer.reverseBytes(trailer.readInt()));
        if (storedChecksum != checksum.getValue() || storedSize != (inf.getBytesWritten() & 0xffffffffL)) {
            throw new ReplayFormatException("Replay file has a corrupt compression trailer");
        }
        if (source.read() != -1) throw new ReplayFormatException("Replay file has data after its compressed frames");
    }

    static boolean hasMagic(byte[] head) {
        return head.length >= 2 && (head[0] & 0xFF) == GZIP_MAGIC_FIRST && (head[1] & 0xFF) == GZIP_MAGIC_SECOND;
    }

    private static void requireHeader(InputStream source) throws IOException {
        CRC32 headerChecksum = new CRC32();
        DataInputStream header = new DataInputStream(new CheckedInputStream(source, headerChecksum));
        byte[] fixed = new byte[FIXED_HEADER_BYTES];
        header.readFully(fixed);
        if (!hasMagic(fixed) || fixed[2] != DEFLATE) {
            throw new ReplayFormatException("Replay file is not gzip compressed");
        }
        int flags = fixed[FLAGS] & 0xFF;
        if ((flags & RESERVED_FLAGS) != 0) throw new ReplayFormatException("Replay file uses reserved gzip header flags");
        if ((flags & FEXTRA) != 0) header.readFully(new byte[littleEndianShort(header)]);
        if ((flags & FNAME) != 0) skipZeroTerminated(header);
        if ((flags & FCOMMENT) != 0) skipZeroTerminated(header);
        if ((flags & FHCRC) != 0) requireHeaderChecksum(source, headerChecksum);
    }

    private static int littleEndianShort(DataInputStream header) throws IOException {
        int low = header.readUnsignedByte();
        return low | (header.readUnsignedByte() << Byte.SIZE);
    }

    private static void skipZeroTerminated(DataInputStream header) throws IOException {
        int value;
        do {
            value = header.readUnsignedByte();
        } while (value != 0);
    }

    private static void requireHeaderChecksum(InputStream source, CRC32 headerChecksum) throws IOException {
        int expected = (int) (headerChecksum.getValue() & HEADER_CRC_MASK);
        int actual = littleEndianShort(new DataInputStream(source));
        if (actual != expected) throw new ReplayFormatException("Replay file has a corrupt gzip header");
    }
}
