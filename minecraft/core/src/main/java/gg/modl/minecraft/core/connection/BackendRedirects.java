package gg.modl.minecraft.core.connection;

import org.jspecify.annotations.Nullable;

public final class BackendRedirects {
    public static final String LOCATION_HEADER = "Location";
    private static final int FIRST_REDIRECT_STATUS = 300;
    private static final int FIRST_NON_REDIRECT_STATUS = 400;

    private BackendRedirects() {
    }

    public static boolean isRedirect(int statusCode) {
        return statusCode >= FIRST_REDIRECT_STATUS && statusCode < FIRST_NON_REDIRECT_STATUS;
    }

    public static String describe(int statusCode, @Nullable String location) {
        String target = location == null || location.isEmpty() ? "another address" : location;
        return "Server redirected (HTTP " + statusCode + ") to " + target
                + "; set the modl server address to the final URL (for example https instead of http)";
    }
}
