package gg.modl.backend.cli;

import java.io.IOException;

public final class InvalidDotenvException extends RuntimeException {

    private InvalidDotenvException(String message) {
        super(message);
    }

    private InvalidDotenvException(String message, IOException cause) {
        super(message, cause);
    }

    static InvalidDotenvException unreadable(IOException cause) {
        return new InvalidDotenvException("./.env could not be read: " + cause, cause);
    }

    static InvalidDotenvException malformedLine(int line) {
        return new InvalidDotenvException("./.env line " + line + " is not NAME=value");
    }

    static InvalidDotenvException malformedValue(int line, String name) {
        return new InvalidDotenvException(
            "./.env line " + line + " is not NAME=value: check the quotes of " + name);
    }
}
