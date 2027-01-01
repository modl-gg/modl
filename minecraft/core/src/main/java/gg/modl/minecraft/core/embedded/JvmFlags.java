package gg.modl.minecraft.core.embedded;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;
import javax.management.openmbean.CompositeData;
import java.lang.management.ManagementFactory;

interface JvmFlags {
    String read(String flag) throws JMException;

    void write(String flag, String value) throws JMException;

    static JvmFlags ofThisJvm() {
        return new JvmFlags() {
            @Override
            public String read(String flag) throws JMException {
                CompositeData option = (CompositeData) platform().invoke(diagnostics(), "getVMOption", new Object[]{flag},
                        new String[]{String.class.getName()});
                return String.valueOf(option.get("value"));
            }

            @Override
            public void write(String flag, String value) throws JMException {
                platform().invoke(diagnostics(), "setVMOption", new Object[]{flag, value},
                        new String[]{String.class.getName(), String.class.getName()});
            }

            private MBeanServer platform() {
                return ManagementFactory.getPlatformMBeanServer();
            }

            private ObjectName diagnostics() throws MalformedObjectNameException {
                return new ObjectName("com.sun.management:type=HotSpotDiagnostic");
            }
        };
    }
}
