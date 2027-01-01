package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.boot.VersionMismatchFailure;
import gg.modl.minecraft.core.boot.VersionMismatchReports;
import gg.modl.minecraft.core.selfupdate.UpdateExchange;
import gg.modl.minecraft.core.util.HttpConnectionOpener;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.VersionCompatibility;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

public final class BackendConnections {
    private static final String API_KEY_HEADER = "X-API-Key";
    private static final String USER_AGENT_HEADER = "User-Agent";
    private static final int KEY_REJECTED_STATUS = HttpURLConnection.HTTP_UNAUTHORIZED;

    private volatile BackendEndpoint endpoint;
    private final BackendClientIdentity identity;
    private final VersionMismatchReports mismatches;
    private final UpdateExchange updates;
    private final List<Runnable> keyRejectedListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> keyAcceptedListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> restartedListeners = new CopyOnWriteArrayList<>();

    public BackendConnections(BackendEndpoint endpoint, BackendClientIdentity identity, VersionMismatchReports mismatches,
                              UpdateExchange updates) {
        this.endpoint = endpoint;
        this.identity = identity;
        this.mismatches = mismatches;
        this.updates = updates;
    }

    public BackendEndpoint endpoint() {
        return endpoint;
    }

    public UpdateExchange updates() {
        return updates;
    }

    public String baseUrl() {
        return endpoint.baseUrl();
    }

    public String resolve(String path) {
        return endpoint.resolve(path);
    }

    public HttpURLConnection open(String path) throws IOException {
        HttpURLConnection connection = HttpConnectionOpener.SYSTEM.open(new URL(endpoint.resolve(path)));
        connection.setInstanceFollowRedirects(false);
        for (Map.Entry<String, String> header : requestHeaders().entrySet()) {
            connection.setRequestProperty(header.getKey(), header.getValue());
        }
        return connection;
    }

    public Map<String, String> requestHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(API_KEY_HEADER, endpoint.getApiKey());
        headers.put(USER_AGENT_HEADER, "modl-minecraft/" + identity.getPluginVersion());
        headers.putAll(identity.compatibilityHeaders());
        headers.put(CompatibilityHeaders.PLUGIN_UPDATE, updates.report().toHeader());
        return headers;
    }

    public void answered(HttpURLConnection connection) {
        PluginUpdateTarget target = PluginUpdateTarget.fromHeaders(connection.getHeaderField(CompatibilityHeaders.PLUGIN_TARGET),
                connection.getHeaderField(CompatibilityHeaders.SERVER_VERSION));
        if (target != null) updates.answered(target);
    }

    public Optional<VersionMismatchFailure> refusal(HttpURLConnection connection, int statusCode) {
        if (statusCode != CompatibilityHeaders.REFUSAL_STATUS) return Optional.empty();
        String compatibility = connection.getHeaderField(CompatibilityHeaders.COMPATIBILITY);
        if (compatibility == null) return Optional.empty();
        return Optional.of(new VersionMismatchFailure(VersionCompatibility.fromHeader(compatibility),
                identity.getPluginVersion(), connection.getHeaderField(CompatibilityHeaders.SERVER_VERSION), baseUrl()));
    }

    public void reportIfRefused(HttpURLConnection connection, int statusCode) {
        if (statusCode == KEY_REJECTED_STATUS) {
            reportKeyRejected();
            return;
        }
        Optional<VersionMismatchFailure> refusal = refusal(connection, statusCode);
        if (refusal.isPresent()) mismatches.report(refusal.get());
    }

    public void useApiKey(String apiKey) {
        endpoint = endpoint.withApiKey(apiKey);
    }

    public void restartedAt(BackendEndpoint moved) {
        endpoint = moved;
        runEach(restartedListeners);
    }

    public Runnable onBackendRestarted(Runnable listener) {
        return subscribe(restartedListeners, listener);
    }

    public Runnable onKeyRejected(Runnable listener) {
        return subscribe(keyRejectedListeners, listener);
    }

    public Runnable onKeyAccepted(Runnable listener) {
        return subscribe(keyAcceptedListeners, listener);
    }

    public Runnable onVersionRefused(Runnable listener) {
        return mismatches.listen(refusal -> listener.run());
    }

    public void reportKeyRejected() {
        runEach(keyRejectedListeners);
    }

    public void reportKeyAccepted() {
        runEach(keyAcceptedListeners);
    }

    private static Runnable subscribe(List<Runnable> listeners, Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    private static void runEach(List<Runnable> listeners) {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    public VersionMismatchFailure mismatchWith(String serverVersion) {
        return new VersionMismatchFailure(VersionCompatibility.between(identity.getPluginVersion(), serverVersion),
                identity.getPluginVersion(), serverVersion, baseUrl());
    }

    public void report(VersionMismatchFailure mismatch) {
        mismatches.report(mismatch);
    }
}
