package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.VersionMismatchFailure;
import gg.modl.minecraft.core.boot.VersionMismatchReports;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.minecraft.core.support.RecordingSelfUpdate;
import gg.modl.update.plugin.PluginServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendConnectionsTest {
    private static final String BASE_URL = "http://127.0.0.1:8080/modl";

    private final VersionMismatchReports mismatches = new VersionMismatchReports();
    private final BackendConnections connections = new BackendConnections(BackendEndpoint.of(BASE_URL, "modl_key"),
            BackendClientIdentity.newBoot(PlatformType.VELOCITY, PluginServerRole.CORE), mismatches, SelfUpdate.NONE);

    @Test
    void everyRequestCarriesTheKeyAndThisBootsCompatibilityHeaders() {
        Map<String, String> headers = connections.requestHeaders();

        assertEquals("modl_key", headers.get("X-API-Key"));
        assertEquals("modl-minecraft/" + PluginInfo.VERSION, headers.get("User-Agent"));
        assertEquals(PluginInfo.VERSION, headers.get(CompatibilityHeaders.PLUGIN_VERSION));
        assertEquals("VELOCITY", headers.get(CompatibilityHeaders.PLATFORM));
        assertEquals("CORE", headers.get(CompatibilityHeaders.SERVER_ROLE));
        assertEquals(headers.get(CompatibilityHeaders.BOOT_ID), connections.requestHeaders().get(CompatibilityHeaders.BOOT_ID));
    }

    @Test
    void everyBootHasItsOwnBootId() {
        BackendConnections otherBoot = new BackendConnections(BackendEndpoint.of(BASE_URL, "modl_key"),
                BackendClientIdentity.newBoot(PlatformType.VELOCITY, PluginServerRole.CORE), mismatches, SelfUpdate.NONE);

        assertNotEquals(connections.requestHeaders().get(CompatibilityHeaders.BOOT_ID),
                otherBoot.requestHeaders().get(CompatibilityHeaders.BOOT_ID));
    }

    @Test
    void anOpenedConnectionNeverFollowsARedirect() throws IOException {
        HttpURLConnection connection = connections.open("/v2/minecraft/startup");
        try {
            assertFalse(connection.getInstanceFollowRedirects());
            assertEquals("modl_key", connection.getRequestProperty("X-API-Key"));
        } finally {
            connection.disconnect();
        }
    }

    @Test
    void pathsResolveAgainstTheEndpoint() {
        assertEquals(BASE_URL + "/v1/minecraft/replays/upload", connections.resolve("/v1/minecraft/replays/upload"));
    }

    @Test
    void onlyAConflictThatNamesTheCompatibilityIsARefusal() throws MalformedURLException {
        assertFalse(connections.refusal(answer(409, Collections.<String, String>emptyMap()), 409).isPresent());
        assertFalse(connections.refusal(answer(400, compatibility("PLUGIN_OLDER")), 400).isPresent());

        VersionMismatchFailure refusal = connections.refusal(answer(409, compatibility("PLUGIN_OLDER")), 409).get();

        assertEquals(VersionCompatibility.PLUGIN_OLDER, refusal.compatibility());
        assertEquals("3.9.0", refusal.serverVersion());
        assertTrue(refusal.reason().contains(BASE_URL));
    }

    @Test
    void aRefusalIsReportedOnlyToTheReportsOfItsOwnLifecycle() throws MalformedURLException {
        List<VersionMismatchFailure> own = new ArrayList<>();
        List<VersionMismatchFailure> other = new ArrayList<>();
        mismatches.listen(own::add);
        new VersionMismatchReports().listen(other::add);

        connections.reportIfRefused(answer(409, compatibility("SERVER_OLDER")), 409);
        connections.reportIfRefused(answer(200, Collections.<String, String>emptyMap()), 200);

        assertEquals(1, own.size());
        assertEquals(VersionCompatibility.SERVER_OLDER, own.get(0).compatibility());
        assertTrue(other.isEmpty());
    }

    @Test
    void everyRequestSendsTheUpdateReportAndEveryAnswerMayNameTheVersionToRun() throws MalformedURLException {
        RecordingSelfUpdate updates = new RecordingSelfUpdate();
        PluginUpdateReport ready = PluginUpdateReport.of(PluginUpdateStatus.RESTART, ReleaseVersion.parse("3.1.0"));
        updates.reports(ready, null);
        BackendConnections following = new BackendConnections(BackendEndpoint.of(BASE_URL, "modl_key"),
                BackendClientIdentity.newBoot(PlatformType.VELOCITY, PluginServerRole.CORE), mismatches, updates);

        following.answered(answer(200, Collections.singletonMap(CompatibilityHeaders.PLUGIN_TARGET, "version=3.1.0;install=false;attempt=2")));
        following.answered(answer(409, Collections.singletonMap(CompatibilityHeaders.SERVER_VERSION, "3.1.4")));
        following.answered(answer(200, Collections.<String, String>emptyMap()));

        assertEquals(ready.toHeader(), following.requestHeaders().get(CompatibilityHeaders.PLUGIN_UPDATE));
        assertEquals(Arrays.asList(new PluginUpdateTarget(ReleaseVersion.parse("3.1.0"), false, 2),
                new PluginUpdateTarget(ReleaseVersion.parse("3.1.4"), true, 0)), updates.targets());
    }

    @Test
    void anUnauthenticatedAnswerReportsTheRejectedKeyAndNoMismatch() throws MalformedURLException {
        List<VersionMismatchFailure> refusals = new ArrayList<>();
        List<String> rejections = new ArrayList<>();
        mismatches.listen(refusals::add);
        Runnable stopListening = connections.onKeyRejected(() -> rejections.add("rejected"));

        connections.reportIfRefused(answer(401, Collections.<String, String>emptyMap()), 401);
        connections.reportIfRefused(answer(403, Collections.<String, String>emptyMap()), 403);
        stopListening.run();
        connections.reportIfRefused(answer(401, Collections.<String, String>emptyMap()), 401);

        assertEquals(Collections.singletonList("rejected"), rejections);
        assertTrue(refusals.isEmpty());
    }

    @Test
    void aRenewedKeyIsSentFromTheNextRequestOnWithTheSameAddressAndBoot() {
        String bootId = connections.requestHeaders().get(CompatibilityHeaders.BOOT_ID);
        List<String> accepted = new ArrayList<>();
        connections.onKeyAccepted(() -> accepted.add("accepted"));

        connections.useApiKey("renewed_key");
        connections.reportKeyAccepted();

        assertEquals("renewed_key", connections.requestHeaders().get("X-API-Key"));
        assertEquals(bootId, connections.requestHeaders().get(CompatibilityHeaders.BOOT_ID));
        assertEquals(BASE_URL + "/v2/minecraft/startup", connections.resolve("/v2/minecraft/startup"));
        assertEquals(Collections.singletonList("accepted"), accepted);
    }

    private static Map<String, String> compatibility(String value) {
        Map<String, String> headers = new HashMap<>();
        headers.put(CompatibilityHeaders.COMPATIBILITY, value);
        headers.put(CompatibilityHeaders.SERVER_VERSION, "3.9.0");
        return headers;
    }

    private static HttpURLConnection answer(int status, Map<String, String> headers) throws MalformedURLException {
        return new HttpURLConnection(URI.create(BASE_URL).toURL()) {
            @Override
            public int getResponseCode() {
                return status;
            }

            @Override
            public String getHeaderField(String name) {
                return headers.get(name);
            }

            @Override
            public void connect() {
            }

            @Override
            public void disconnect() {
            }

            @Override
            public boolean usingProxy() {
                return false;
            }
        };
    }
}
