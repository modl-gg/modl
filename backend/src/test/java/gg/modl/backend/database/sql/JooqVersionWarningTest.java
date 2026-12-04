package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

class JooqVersionWarningTest {
    private static final String JOOQ_EXECUTE_CONTEXT = "org.jooq.impl.DefaultExecuteContext";
    private static final String JOOQ_VERSION_LOGGER_FIELD = "logVersionSupport";
    private static final String JOOQ_LOGGER_DELEGATE_FIELD = "slf4j";

    @Test
    void theLoggerNameIsTheOneJooqLogsItsVersionWarningTo() throws ReflectiveOperationException {
        Object versionLogger = staticField(Class.forName(JOOQ_EXECUTE_CONTEXT), JOOQ_VERSION_LOGGER_FIELD);
        Logger delegate = Logger.class.cast(instanceField(versionLogger, JOOQ_LOGGER_DELEGATE_FIELD));

        assertEquals(JooqVersionWarning.LOGGER, delegate.getName());
    }

    @Test
    void theServerTurnsTheJooqVersionWarningOff() throws IOException {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertEquals("OFF", properties.getProperty("logging.level." + JooqVersionWarning.LOGGER));
    }

    private static Object staticField(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static Object instanceField(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
