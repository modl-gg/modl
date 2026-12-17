package gg.modl.backend.database.sql;

import gg.modl.backend.database.DatabaseDialect;
import org.jspecify.annotations.Nullable;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import javax.sql.DataSource;

final class DriverDataSource implements DataSource {
    static final Duration DEFAULT_LOGIN_TIMEOUT = Duration.ofSeconds(10);
    static final Duration NO_SOCKET_TIMEOUT = Duration.ZERO;

    private static final String USER = "user";
    private static final String PASSWORD = "password";
    private static final String CONNECT_TIMEOUT_PROPERTY = "connectTimeout";
    private static final String SOCKET_TIMEOUT_PROPERTY = "socketTimeout";
    private static final String POSTGRESQL_LOGIN_TIMEOUT_PROPERTY = "loginTimeout";
    private static final Executor ON_CALLER = Runnable::run;

    private final DatabaseDialect dialect;
    private final Driver driver;
    private final String url;
    private final Properties properties;
    private final Duration socketTimeout;
    private volatile Duration loginTimeout;

    private DriverDataSource(DatabaseDialect dialect, Driver driver, String url, Properties properties, Duration socketTimeout,
                             Duration loginTimeout) {
        this.dialect = dialect;
        this.driver = driver;
        this.url = url;
        this.properties = properties;
        this.socketTimeout = socketTimeout;
        this.loginTimeout = loginTimeout;
    }

    static DriverDataSource of(SqlDatabaseProperties database) {
        DatabaseDialect dialect = database.dialect();
        Properties properties = new Properties();
        putIfPresent(properties, USER, database.username());
        putIfPresent(properties, PASSWORD, database.password());
        return new DriverDataSource(dialect, loadDriver(dialect), database.externalUrl().orElseThrow(), properties,
            NO_SOCKET_TIMEOUT, DEFAULT_LOGIN_TIMEOUT);
    }

    DriverDataSource withProperty(String name, String value) {
        Properties copy = copyOf(properties);
        copy.setProperty(name, value);
        return new DriverDataSource(dialect, driver, url, copy, socketTimeout, loginTimeout);
    }

    DriverDataSource withSocketTimeout(Duration timeout) {
        return new DriverDataSource(dialect, driver, url, properties, timeout, loginTimeout);
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = driver.connect(url, loginProperties(loginTimeout));
        if (connection == null) {
            throw new SQLException("The " + driver.getClass().getName() + " driver does not accept the configured URL");
        }
        try {
            connection.setNetworkTimeout(ON_CALLER, Math.toIntExact(socketTimeout.toMillis()));
            return connection;
        } catch (SQLException | RuntimeException e) {
            closeAfterFailure(connection, e);
            throw e;
        }
    }

    private Properties loginProperties(Duration login) {
        Properties connect = copyOf(properties);
        String timeout = String.valueOf(dialect.isMysqlFamily() ? login.toMillis() : login.toSeconds());
        connect.setProperty(CONNECT_TIMEOUT_PROPERTY, timeout);
        connect.setProperty(SOCKET_TIMEOUT_PROPERTY, timeout);
        if (!dialect.isMysqlFamily()) {
            connect.setProperty(POSTGRESQL_LOGIN_TIMEOUT_PROPERTY, timeout);
        }
        return connect;
    }

    private static Properties copyOf(Properties properties) {
        Properties copy = new Properties();
        copy.putAll(properties);
        return copy;
    }

    private static void closeAfterFailure(Connection connection, Exception failure) {
        try {
            connection.close();
        } catch (SQLException e) {
            failure.addSuppressed(e);
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLFeatureNotSupportedException("Credentials come from the modl database settings");
    }

    @Override
    public @Nullable PrintWriter getLogWriter() {
        return null;
    }

    @Override
    public void setLogWriter(PrintWriter out) {
    }

    @Override
    public void setLoginTimeout(int seconds) {
        loginTimeout = seconds > 0 ? Duration.ofSeconds(seconds) : DEFAULT_LOGIN_TIMEOUT;
    }

    @Override
    public int getLoginTimeout() {
        return Math.toIntExact(loginTimeout.toSeconds());
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        if (type.isInstance(this)) {
            return type.cast(this);
        }
        throw new SQLException("Not a wrapper for " + type.getName());
    }

    @Override
    public boolean isWrapperFor(Class<?> type) {
        return type.isInstance(this);
    }

    private static Driver loadDriver(DatabaseDialect dialect) {
        try {
            Class<?> driverClass = Class.forName(dialect.driverClassName(), true, DriverDataSource.class.getClassLoader());
            return (Driver) driverClass.getConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("The " + dialect + " JDBC driver " + dialect.driverClassName() + " could not be loaded", e);
        }
    }

    private static void putIfPresent(Properties properties, String name, @Nullable String value) {
        if (value != null) {
            properties.setProperty(name, value);
        }
    }
}
