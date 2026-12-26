package gg.modl.minecraft.core.util;

public final class TemporaryStatus {
    private static final int REQUEST_TIMEOUT = 408;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int FIRST_SERVER_ERROR = 500;
    private static final int LAST_SERVER_ERROR = 599;

    private TemporaryStatus() {
    }

    public static boolean isTemporary(int statusCode) {
        return statusCode == REQUEST_TIMEOUT || statusCode == TOO_MANY_REQUESTS
                || (statusCode >= FIRST_SERVER_ERROR && statusCode <= LAST_SERVER_ERROR);
    }
}
