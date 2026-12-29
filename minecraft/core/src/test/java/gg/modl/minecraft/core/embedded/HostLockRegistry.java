package gg.modl.minecraft.core.embedded;

import gg.modl.update.host.HostLocks;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

final class HostLockRegistry {
    private static final String OBJECT = Object.class.getName();

    private HostLockRegistry() {
    }

    static Object keptChannel(Path lockFile) throws JMException {
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName(HostLocks.REGISTRY_NAME);
        if (!server.isRegistered(name)) return null;
        String key = HostLocks.RegistryEntry.KEPT_CHANNEL.key(lockFile.toAbsolutePath().normalize().toString());
        Object kept = server.invoke(name, HostLocks.REGISTRY_OPERATION, new Object[] {key, new AtomicReference<Object>()},
                new String[] {OBJECT, OBJECT});
        return kept == null ? null : ((AtomicReference<?>) kept).get();
    }
}
