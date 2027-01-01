package gg.modl.backend.infrastructure.overload;

import java.io.IOException;
import java.io.InputStream;

final class JsonValues {
    private static final int MAX_DEPTH = 64;
    private static final int BUFFER_BYTES = 8 * 1024;

    private final int maxValues;
    private boolean inText;
    private boolean escaped;
    private int depth;
    private int values = 1;

    private JsonValues(int maxValues) {
        this.maxValues = maxValues;
    }

    static int count(InputStream json, int maxValues) throws IOException {
        JsonValues counted = new JsonValues(maxValues);
        byte[] buffer = new byte[BUFFER_BYTES];
        for (int read = json.read(buffer); read >= 0; read = json.read(buffer)) {
            for (int index = 0; index < read; index++) {
                counted.accept(buffer[index]);
            }
        }
        return counted.values;
    }

    private void accept(byte next) throws IOException {
        if (inText) {
            insideText(next);
            return;
        }
        switch (next) {
            case '"' -> inText = true;
            case '{', '[' -> open();
            case '}', ']' -> close();
            case ',' -> countOne();
            default -> requirePlain(next);
        }
    }

    private void insideText(byte next) {
        if (escaped) {
            escaped = false;
        } else if (next == '\\') {
            escaped = true;
        } else if (next == '"') {
            inText = false;
        }
    }

    private void open() throws IOException {
        depth++;
        countOne();
        if (depth > MAX_DEPTH) {
            throw RequestBodyRefusedException.malformed();
        }
    }

    private void close() throws IOException {
        depth--;
        if (depth < 0) {
            throw RequestBodyRefusedException.malformed();
        }
    }

    private void countOne() throws IOException {
        values++;
        if (values > maxValues) {
            throw RequestBodyRefusedException.tooManyValues(maxValues);
        }
    }

    private static void requirePlain(byte next) throws IOException {
        boolean letter = (next >= 'a' && next <= 'z') || (next >= 'A' && next <= 'Z');
        boolean number = (next >= '0' && next <= '9') || next == '-' || next == '+' || next == '.';
        boolean separator = next == ':' || next == ' ' || next == '\n' || next == '\r' || next == '\t';
        if (!letter && !number && !separator) {
            throw RequestBodyRefusedException.malformed();
        }
    }
}
