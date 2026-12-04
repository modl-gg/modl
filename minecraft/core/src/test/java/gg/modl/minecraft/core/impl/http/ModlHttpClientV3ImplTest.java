package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModlHttpClientV3ImplTest {
    private final ModlHttpClientV3Impl client =
            new ModlHttpClientV3Impl(TestConnections.to("http://localhost", "api-key"), false);

    @AfterEach
    void shutdownClient() {
        client.shutdown();
    }

    @Test
    void shutdownStopsEveryRequestLane() {
        ThreadPoolExecutor login = (ThreadPoolExecutor) client.loginLane.executor();
        ThreadPoolExecutor background = (ThreadPoolExecutor) client.backgroundLane.executor();

        client.shutdown();

        assertTrue(login.isShutdown());
        assertTrue(background.isShutdown());
    }

    @Test
    void loginAndBackgroundLanesDoNotShareThreads() {
        assertNotEquals(client.loginLane.executor(), client.backgroundLane.executor());
    }

    @Test
    void newHttpExecutorThreadsAreDaemonAndNamed() {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) client.backgroundLane.executor();

        Thread thread = executor.getThreadFactory().newThread(() -> {});

        assertTrue(thread.isDaemon());
        assertTrue(thread.getName().startsWith("modl-http-v3-"));
    }

    @Test
    void saturatedExecutorYieldsFailedFutureInsteadOfThrowing() {
        ((ThreadPoolExecutor) client.backgroundLane.executor()).shutdown();

        CompletableFuture<PunishmentTypesResponse> future = client.getPunishmentTypes();

        assertTrue(future.isCompletedExceptionally());
        Throwable captured = future.handle((response, failure) -> failure).join();
        assertInstanceOf(PanelUnavailableException.class, captured);
    }
}
