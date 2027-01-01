package gg.modl.backend.embedded;

import gg.modl.backend.database.sql.DatabaseEviction;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

final class EmbeddedServerHandle implements AutoCloseable, Supplier<Map<String, String>> {
    private static final Duration CLOSE_TIME = Duration.ofSeconds(40);

    private final ConfigurableApplicationContext context;
    private final DatabaseEviction database;
    private final Duration closeTime;
    private final EmbeddedServerDescriptor descriptor;
    private final ClassLoader serverClassLoader;
    private final ServerResources serverResources;
    private final AtomicBoolean closed = new AtomicBoolean();

    EmbeddedServerHandle(ConfigurableApplicationContext context, ClassLoader serverClassLoader, ServerResources serverResources) {
        this(context, serverClassLoader, serverResources, CLOSE_TIME);
    }

    EmbeddedServerHandle(ConfigurableApplicationContext context, ClassLoader serverClassLoader, ServerResources serverResources,
                         Duration closeTime) {
        this.database = context.getBean(DatabaseEviction.class);
        this.closeTime = closeTime;
        this.context = context;
        this.descriptor = new EmbeddedServerDescriptor(context);
        this.serverClassLoader = serverClassLoader;
        this.serverResources = serverResources;
    }

    @Override
    public Map<String, String> get() {
        return ServerClassLoader.call(serverClassLoader, descriptor::describe);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        ServerClassLoader.call(serverClassLoader, () -> {
            CountDownLatch stopped = new CountDownLatch(1);
            try {
                watchTheClose(stopped);
            } finally {
                closeAndRelease(stopped);
            }
            return null;
        });
    }

    private void watchTheClose(CountDownLatch stopped) {
        boolean watched = false;
        try {
            Thread.ofPlatform().daemon().name("modl-database-eviction").start(() -> evictUnlessStopped(stopped));
            watched = true;
        } finally {
            if (!watched) {
                database.evict();
            }
        }
    }

    private void closeAndRelease(CountDownLatch stopped) {
        try {
            closeContext();
        } finally {
            stopped.countDown();
            serverResources.release();
        }
    }

    private void closeContext() {
        boolean clean = false;
        try {
            try {
                stopListening();
            } finally {
                context.close();
            }
            clean = true;
        } finally {
            if (!clean) {
                database.evict();
            }
        }
    }

    private void evictUnlessStopped(CountDownLatch stopped) {
        try {
            if (!stopped.await(closeTime.toMillis(), TimeUnit.MILLISECONDS)) {
                database.evict();
            }
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        }
    }

    private void stopListening() {
        if (context instanceof WebServerApplicationContext web && web.getWebServer() instanceof TomcatWebServer tomcat) {
            for (Connector connector : tomcat.getTomcat().getService().findConnectors()) {
                connector.getProtocolHandler().closeServerSocketGraceful();
            }
        }
    }
}
