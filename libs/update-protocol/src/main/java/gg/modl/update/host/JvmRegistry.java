package gg.modl.update.host;

import javax.management.InstanceAlreadyExistsException;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import javax.management.StandardMBean;
import java.lang.management.ManagementFactory;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class JvmRegistry {
    public static final String OPERATION = "putIfAbsent";

    private static final String OBJECT = Object.class.getName();

    private final ObjectName name;
    private final String description;

    public JvmRegistry(String objectName, String description) {
        this.name = objectName(objectName);
        this.description = description;
    }

    @SuppressWarnings("unchecked")
    public <T> T shared(String key, T created) {
        if (created.getClass().getClassLoader() != null) {
            throw new IllegalArgumentException("The " + description + " registry shares only JDK types, not " + created.getClass().getName());
        }
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        try {
            if (!server.isRegistered(name)) {
                register(server);
            }
            Object existing = server.invoke(name, OPERATION, new Object[] {key, created}, new String[] {OBJECT, OBJECT});
            return existing == null ? created : (T) existing;
        } catch (JMException e) {
            throw new IllegalStateException("The " + description + " registry is not available", e);
        }
    }

    private void register(MBeanServer server) throws JMException {
        StandardMBean registry = new StandardMBean(new ConcurrentHashMap<String, Object>(), ConcurrentMap.class, false);
        try {
            server.registerMBean(registry, name);
        } catch (InstanceAlreadyExistsException registeredByAnotherStart) {
            return;
        }
    }

    private static ObjectName objectName(String objectName) {
        try {
            return new ObjectName(objectName);
        } catch (JMException e) {
            throw new IllegalArgumentException("Invalid registry name " + objectName, e);
        }
    }
}
