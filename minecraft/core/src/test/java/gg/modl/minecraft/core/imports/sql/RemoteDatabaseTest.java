package gg.modl.minecraft.core.imports.sql;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RemoteDatabaseTest {
    @Test
    void aSilentMariaDbConnectionEndsAfterTenMinutes() {
        Properties settings = settings(JdbcDriver.MARIADB, Map.of("socketTimeout", "0", "tcpKeepAlive", "false"));

        assertEquals("600000", settings.getProperty("socketTimeout"));
        assertEquals("true", settings.getProperty("tcpKeepAlive"));
        assertEquals("10000", settings.getProperty("connectTimeout"));
        assertEquals("false", settings.getProperty("allowLocalInfile"));
    }

    @Test
    void aSilentPostgresqlConnectionEndsAfterTenMinutes() {
        Properties settings = settings(JdbcDriver.POSTGRESQL, Map.of("socketTimeout", "0", "tcpKeepAlive", "false"));

        assertEquals("600", settings.getProperty("socketTimeout"));
        assertEquals("true", settings.getProperty("tcpKeepAlive"));
        assertEquals("10", settings.getProperty("connectTimeout"));
        assertEquals("true", settings.getProperty("readOnly"));
    }

    @Test
    void onlyAllowedPropertiesOfTheConfigurationReachTheDriver() {
        Properties settings = settings(JdbcDriver.POSTGRESQL, Map.of("sslmode", "require", "socketFactory", "evil.Factory"));

        assertEquals("require", settings.getProperty("sslmode"));
        assertNull(settings.getProperty("socketFactory"));
        assertEquals("modl", settings.getProperty("user"));
        assertEquals("secret", settings.getProperty("password"));
    }

    private static Properties settings(JdbcDriver driver, Map<String, String> configured) {
        return RemoteDatabase.builder().driver(driver).host("db").port(3306).database("bans").username("modl")
                .password(DatabasePassword.of("secret")).properties(configured).build().settings();
    }
}
