package gg.modl.backend.embedded;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.sql.DatabaseEviction;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.env.MockEnvironment;

class EmbeddedServerHandleTest {
    private final ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    private final DatabaseEviction database = mock(DatabaseEviction.class);

    @Test
    void aCloseThatHangsGivesUpTheDatabase() {
        CountDownLatch evicted = new CountDownLatch(1);
        doAnswer(call -> {
            evicted.countDown();
            return null;
        }).when(database).evict();
        doAnswer(call -> {
            evicted.await();
            return null;
        }).when(context).close();

        handle(Duration.ofMillis(50)).close();

        verify(database).evict();
    }

    @Test
    void anOrdinaryCloseLeavesTheDatabaseToTheContext() {
        handle(Duration.ofMinutes(1)).close();

        verify(context).close();
        verify(database, never()).evict();
    }

    @Test
    void aCloseThatRunsOutOfMemoryGivesUpTheDatabaseAtOnce() {
        doThrow(new OutOfMemoryError("Java heap space")).when(context).close();

        assertThrows(OutOfMemoryError.class, () -> handle(Duration.ofMinutes(1)).close());

        verify(database).evict();
    }

    private EmbeddedServerHandle handle(Duration closeTime) {
        when(context.getBean(DatabaseEviction.class)).thenReturn(database);
        when(context.getEnvironment()).thenReturn(new MockEnvironment().withProperty("local.server.port", "8080"));
        ServerResources resources = mock(ServerResources.class);
        return new EmbeddedServerHandle(context, getClass().getClassLoader(), resources, closeTime);
    }
}
