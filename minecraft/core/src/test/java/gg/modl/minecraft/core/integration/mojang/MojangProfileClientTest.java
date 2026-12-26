package gg.modl.minecraft.core.integration.mojang;

import gg.modl.minecraft.core.support.StubConnectionOpener;
import gg.modl.minecraft.core.support.StubHttpConnection;
import org.junit.jupiter.api.Test;

import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MojangProfileClientTest {
    private static final UUID MOJANG_ACCOUNT = UUID.fromString("00112233-4455-4677-8899-aabbccddeeff");

    @Test
    void fourLookupsAreInFlightAtOnce() throws Exception {
        CountDownLatch inFlight = new CountDownLatch(4);
        CountDownLatch release = new CountDownLatch(1);
        MojangProfileClient client = new MojangProfileClient(url -> {
            inFlight.countDown();
            try {
                assertTrue(release.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                throw new InterruptedIOException("The lookup was stopped");
            }
            return new StubHttpConnection(url, HttpURLConnection.HTTP_NO_CONTENT, "", null);
        });
        try {
            List<CompletableFuture<WebPlayer>> lookups = new ArrayList<>();
            for (int account = 0; account < 4; account++) {
                lookups.add(client.get(new UUID(MOJANG_ACCOUNT.getMostSignificantBits(), account)));
            }

            assertTrue(inFlight.await(5, TimeUnit.SECONDS));
            release.countDown();
            for (CompletableFuture<WebPlayer> lookup : lookups) assertFalse(lookup.get(5, TimeUnit.SECONDS).isValid());
        } finally {
            release.countDown();
            client.shutdown();
        }
    }

    @Test
    void aLookupAfterTheShutdownFails() {
        StubConnectionOpener opener = new StubConnectionOpener();
        MojangProfileClient client = new MojangProfileClient(opener);
        client.shutdown();

        assertThrows(ExecutionException.class, () -> client.get(MOJANG_ACCOUNT).get(2, TimeUnit.SECONDS));
        assertEquals(0, opener.openCount());
    }

    @Test
    void lookupReturnsResultWithoutBlockingCaller() throws Exception {
        StubConnectionOpener opener = new StubConnectionOpener().respondWith(HttpURLConnection.HTTP_OK,
                "{\"name\":\"byteful\",\"id\":\"00112233445566778899aabbccddeeff\"}");
        MojangProfileClient client = new MojangProfileClient(opener);
        try {
            Thread callerThread = Thread.currentThread();
            CompletableFuture<WebPlayer> lookup = client.get(MOJANG_ACCOUNT);
            WebPlayer result = lookup.get(2, TimeUnit.SECONDS);

            assertEquals(1, opener.openCount());
            assertTrue(result.isValid());
            assertEquals("byteful", result.getName());
            assertEquals(UUID.fromString("00112233-4455-6677-8899-aabbccddeeff"), result.getUuid());
            assertNotNull(opener.lastConnectionThread());
            assertNotEquals(callerThread, opener.lastConnectionThread());
        } finally {
            client.shutdown();
        }
    }

    @Test
    void aVerifiedDefaultSkinIsKnownSoResettingTheSkinCanLiftASkinBan() throws Exception {
        assertEquals(SkinTextures.DEFAULT_SKIN, skinOfProfileWith("{\"textures\":{}}"));
    }

    @Test
    void aProfileWithoutTexturesLeavesTheSkinUnknown() throws Exception {
        assertNull(skinOfProfileWith("{}"));
    }

    private static String skinOfProfileWith(String decodedTextures) throws Exception {
        String value = Base64.getEncoder().encodeToString(decodedTextures.getBytes(StandardCharsets.UTF_8));
        StubConnectionOpener opener = new StubConnectionOpener().respondWith(HttpURLConnection.HTTP_OK,
                "{\"name\":\"Steve\",\"id\":\"00112233445546778899aabbccddeeff\",\"properties\":[{\"name\":\"textures\",\"value\":\""
                        + value + "\"}]}");
        MojangProfileClient client = new MojangProfileClient(opener);
        try {
            return client.get(MOJANG_ACCOUNT).get(2, TimeUnit.SECONDS).getSkin();
        } finally {
            client.shutdown();
        }
    }

    @Test
    void anOfflineUuidIsRefusedWithoutARequest() throws Exception {
        StubConnectionOpener opener = new StubConnectionOpener().respondWith(HttpURLConnection.HTTP_OK,
                "{\"name\":\"byteful\",\"id\":\"00112233445566778899aabbccddeeff\"}");
        MojangProfileClient client = new MojangProfileClient(opener);
        try {
            UUID offline = UUID.nameUUIDFromBytes("OfflinePlayer:byteful".getBytes(StandardCharsets.UTF_8));

            assertFalse(client.get(offline).get(2, TimeUnit.SECONDS).isValid());
            assertEquals(0, opener.openCount());
        } finally {
            client.shutdown();
        }
    }

    @Test
    void aMojangAccountIsLookedUpAtTheSessionEndpoint() throws Exception {
        StubConnectionOpener opener = new StubConnectionOpener().respondWith(HttpURLConnection.HTTP_OK,
                "{\"name\":\"byteful\",\"id\":\"00112233445566778899aabbccddeeff\"}");
        MojangProfileClient client = new MojangProfileClient(opener);
        try {
            client.get(MOJANG_ACCOUNT).get(2, TimeUnit.SECONDS);

            assertEquals(1, opener.openCount());
            assertEquals("https://sessionserver.mojang.com/session/minecraft/profile/00112233445546778899aabbccddeeff",
                    opener.lastUrl().toString());
        } finally {
            client.shutdown();
        }
    }

    @Test
    void lookupFailureReturnsInvalidGracefully() throws Exception {
        StubConnectionOpener opener = new StubConnectionOpener().respondWith(HttpURLConnection.HTTP_INTERNAL_ERROR, "");
        MojangProfileClient client = new MojangProfileClient(opener);
        try {
            WebPlayer result = client.get(MOJANG_ACCOUNT).get(2, TimeUnit.SECONDS);

            assertEquals(1, opener.openCount());
            assertFalse(result.isValid());
        } finally {
            client.shutdown();
        }
    }
}
