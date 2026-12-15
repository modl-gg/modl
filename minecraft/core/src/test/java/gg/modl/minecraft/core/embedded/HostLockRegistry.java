package gg.modl.minecraft.core.embedded;

import gg.modl.update.HostLocks;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class HostLockRegistry {
    private static final String OBJECT = Object.class.getName();

    private HostLockRegistry() {
    }

    static int keptChannels() throws JMException {
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName(HostLocks.REGISTRY_NAME);
        if (!server.isRegistered(name)) return 0;
        Object kept = server.invoke(name, HostLocks.REGISTRY_OPERATION,
                new Object[] {HostLocks.RegistryEntry.KEPT_CHANNELS.key(""), new CopyOnWriteArrayList<Object>()},
                new String[] {OBJECT, OBJECT});
        return kept == null ? 0 : ((List<?>) kept).size();
    }
}
