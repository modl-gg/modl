package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.util.HttpConnectionOpener;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.function.Predicate;

final class PanelHealthProbe implements Predicate<BackendEndpoint> {
    private static final String HEALTH_PATH = "/v1/health";
    private static final int TIMEOUT_MILLIS = 5_000;

    @Override
    public boolean test(BackendEndpoint endpoint) {
        HttpURLConnection connection = null;
        try {
            connection = HttpConnectionOpener.SYSTEM.open(new URL(endpoint.resolve(HEALTH_PATH)));
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            return connection.getResponseCode() == HttpURLConnection.HTTP_OK;
        } catch (IOException silent) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
