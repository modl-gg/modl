package gg.modl.backend.infrastructure.exception;

public final class UnknownEndpoint {
    private static final String MESSAGE_PREFIX = "No endpoint found for ";

    private UnknownEndpoint() {
    }

    public static String message(String method, String path) {
        return MESSAGE_PREFIX + method + " " + path;
    }
}
