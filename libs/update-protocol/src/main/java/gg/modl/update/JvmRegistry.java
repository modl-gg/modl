package gg.modl.update;

import javax.management.InstanceAlreadyExistsException;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import javax.management.modelmbean.InvalidTargetObjectTypeException;
import javax.management.modelmbean.ModelMBeanInfoSupport;
import javax.management.modelmbean.ModelMBeanOperationInfo;
import javax.management.modelmbean.RequiredModelMBean;
import java.lang.management.ManagementFactory;
import java.util.concurrent.ConcurrentHashMap;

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
        ConcurrentHashMap<String, Object> entries = new ConcurrentHashMap<String, Object>();
        ModelMBeanOperationInfo putIfAbsent;
        try {
            putIfAbsent = new ModelMBeanOperationInfo(OPERATION, ConcurrentHashMap.class.getMethod(OPERATION, Object.class, Object.class));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("ConcurrentHashMap has no putIfAbsent", e);
        }
        ModelMBeanInfoSupport info = new ModelMBeanInfoSupport(ConcurrentHashMap.class.getName(), description, null, null,
            new ModelMBeanOperationInfo[] {putIfAbsent}, null);
        RequiredModelMBean registry = new RequiredModelMBean(info);
        try {
            registry.setManagedResource(entries, "ObjectReference");
        } catch (InvalidTargetObjectTypeException e) {
            throw new IllegalStateException("The " + description + " registry could not manage its entries", e);
        }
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
