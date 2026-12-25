package gg.modl.backend.support.sql;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

final class DatabaseServer {
    private final DialectTarget target;
    private final String address;
    private final String user;
    private final String password;
    private final Driver driver;

    DatabaseServer(DialectTarget target, String host, int port, String user, String password) {
        this.target = target;
        this.address = host + ":" + port;
        this.user = user;
        this.password = password;
        this.driver = newDriver(target);
    }

    DialectTarget target() {
        return target;
    }

    String url(String database) {
        return target.dialect().urlPrefix() + address + "/" + database;
    }

    Connection connect(String url) throws SQLException {
        Properties credentials = new Properties();
        credentials.setProperty("user", user);
        credentials.setProperty("password", password);
        return driver.connect(url, credentials);
    }

    void execute(String url, String sql) {
        try (Connection connection = connect(url); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not run " + sql + " on " + target, e);
        }
    }

    private static Driver newDriver(DialectTarget target) {
        try {
            return Class.forName(target.dialect().driverClassName()).asSubclass(Driver.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not load the JDBC driver of " + target, e);
        }
    }
}
