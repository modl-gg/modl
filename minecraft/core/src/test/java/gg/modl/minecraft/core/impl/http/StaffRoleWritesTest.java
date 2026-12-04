package gg.modl.minecraft.core.impl.http;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.http.request.RolePermissionChange;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.proto.modl.v1.UpdateRolePermissionsRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StaffRoleWritesTest {
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<byte[]> body = new AtomicReference<>();
    private HttpServer server;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getRawPath());
            body.set(readAll(exchange.getRequestBody()));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        client = new ModlHttpClientV3Impl(
                TestConnections.to("http://127.0.0.1:" + server.getAddress().getPort(), "api-key"), false);
    }

    @AfterEach
    void stopServer() {
        client.shutdown();
        server.stop(0);
    }

    @Test
    void aStaffRoleChangeReachesTheBackend() throws Exception {
        client.updateStaffRole("staff 1", "Triage", "issuer-1").get(5, TimeUnit.SECONDS);

        assertEquals("PUT", method.get());
        assertEquals("/v3/minecraft/staff/staff%201/role", path.get());
        MinecraftUpdateStaffRoleRequest sent = MinecraftUpdateStaffRoleRequest.parseFrom(body.get());
        assertEquals("Triage", sent.getRole());
        assertEquals("issuer-1", sent.getIssuerId());
    }

    @Test
    void aRolePermissionChangeReachesTheBackend() throws Exception {
        RolePermissionChange change = RolePermissionChange.between(Arrays.asList("ticket.reply.all"),
                Arrays.asList("punishment.view", "ticket.view.all"));
        client.updateRolePermissions("moderator", change, "issuer-1").get(5, TimeUnit.SECONDS);

        assertEquals("PUT", method.get());
        assertEquals("/v3/minecraft/roles/moderator/permissions", path.get());
        UpdateRolePermissionsRequest sent = UpdateRolePermissionsRequest.parseFrom(body.get());
        assertEquals(Arrays.asList("punishment.view", "ticket.view.all"), sent.getGrantList());
        assertEquals(Arrays.asList("ticket.reply.all"), sent.getRevokeList());
        assertEquals("issuer-1", sent.getIssuerId());
    }

    @Test
    void theJdkClientAcceptsEveryMethodTheTransportCanSend() throws Exception {
        for (HttpMethod candidate : HttpMethod.values()) {
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1/").toURL().openConnection();
            assertDoesNotThrow(() -> connection.setRequestMethod(candidate.name()), candidate.name());
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }
}
