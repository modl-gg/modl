package gg.modl.backend.support.sql;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.sql.SqlDatabaseProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class TestDialects {
    public static final DialectTarget SQLITE = new DialectTarget("sqlite", DatabaseDialect.SQLITE);

    private static final List<DialectTarget> ALL = Stream.concat(Stream.of(SQLITE), ExternalDatabases.read().stream()).toList();
    private static final String REQUIRE_ALL = "MODL_REQUIRE_ALL_DIALECTS";
    private static final String SELECTED = "MODL_TEST_DIALECTS";
    private static final String ADMIN_USER = "root";
    private static final String APPLICATION_USER = "modl_app";
    private static final String APPLICATION_PRIVILEGES = "SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES";
    private static final String TEST_DATABASES = "`modl\\_test\\_%`";
    private static final String PASSWORD = "modl-test";
    private static final String SHARED_PORT = "modl.test.port.";
    private static final String SHARED_HOST = "127.0.0.1";
    private static final int POOL_SIZE = 4;
    private static final Map<String, DatabaseServer> SERVERS = new ConcurrentHashMap<>();
    private static final AtomicInteger DATABASES = new AtomicInteger();
    private static final String DATABASE_PREFIX = "modl_test_" + ProcessHandle.current().pid() + "_"
        + System.currentTimeMillis() / 1000 + "_";
    private static volatile @Nullable List<DialectTarget> selection;

    private TestDialects() {
    }

    public static List<DialectTarget> available() {
        List<DialectTarget> targets = selection;
        if (targets == null) {
            targets = selected();
            targets.stream().filter(target -> !target.isSqlite()).forEach(TestDialects::sharedPort);
            selection = targets;
        }
        return targets;
    }

    public static DialectTarget named(String name) {
        return ALL.stream()
            .filter(target -> target.name().equals(name))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown test dialect " + name + ", expected one of " + ALL));
    }

    public static Stream<DialectTarget> availableStream() {
        return available().stream();
    }

    public static List<DialectTarget> external() {
        return available().stream().filter(target -> !target.isSqlite()).toList();
    }

    public static SqlDatabaseProperties freshDatabase(DialectTarget target) {
        if (target.isSqlite()) {
            return new SqlDatabaseProperties(null, null, null, null, null);
        }
        String name = newDatabaseName();
        execute(target, "CREATE DATABASE " + name);
        if (target.dialect() == DatabaseDialect.POSTGRESQL) {
            DatabaseServer server = server(target);
            server.execute(server.url(name),
                "CREATE SCHEMA " + APPLICATION_USER + " AUTHORIZATION " + APPLICATION_USER);
            useApplicationSchema(target, name);
        }
        return database(target, name);
    }

    static SqlDatabaseProperties postgresqlCopy(DialectTarget target, String template) {
        String name = newDatabaseName();
        execute(target, "CREATE DATABASE " + name + " TEMPLATE " + template);
        useApplicationSchema(target, name);
        return database(target, name);
    }

    public static SqlDatabaseProperties signedInAsNewUser(DialectTarget target, SqlDatabaseProperties database, String user) {
        execute(target, createUser(target, user));
        return new SqlDatabaseProperties(database.externalUrl().orElseThrow(), user, PASSWORD, POOL_SIZE, null);
    }

    public static void dropUser(DialectTarget target, String user) {
        execute(target, target.dialect() == DatabaseDialect.POSTGRESQL ? "DROP ROLE IF EXISTS " + user
            : "DROP USER IF EXISTS '" + user + "'@'%'");
    }

    private static String newDatabaseName() {
        return DATABASE_PREFIX + DATABASES.incrementAndGet();
    }

    private static SqlDatabaseProperties database(DialectTarget target, String name) {
        return new SqlDatabaseProperties(server(target).url(name), APPLICATION_USER, PASSWORD, POOL_SIZE, null);
    }

    private static void useApplicationSchema(DialectTarget target, String database) {
        execute(target, "ALTER ROLE " + APPLICATION_USER + " IN DATABASE " + database + " SET search_path = " + APPLICATION_USER);
    }

    public static String databaseName(SqlDatabaseProperties database) {
        String url = database.externalUrl().orElseThrow();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    static void drop(DialectTarget target, SqlDatabaseProperties database) {
        if (database.externalUrl().isPresent()) {
            execute(target, dropDatabase(target, databaseName(database)));
        }
    }

    public static void execute(DialectTarget target, String sql) {
        DatabaseServer server = server(target);
        server.execute(adminUrl(server), sql);
    }

    public static void executeIn(DialectTarget target, SqlDatabaseProperties database, String sql) {
        String url = database.externalUrl().orElseThrow();
        server(target).execute(target.dialect() == DatabaseDialect.POSTGRESQL ? url + "?currentSchema=" + APPLICATION_USER : url, sql);
    }

    static Connection connect(DialectTarget target, SqlDatabaseProperties database) throws SQLException {
        return server(target).connect(database.externalUrl().orElseThrow());
    }

    private static List<DialectTarget> selected() {
        if (Boolean.parseBoolean(System.getenv(REQUIRE_ALL))) {
            return ALL;
        }
        String names = System.getenv(SELECTED);
        if (names == null || names.isBlank()) {
            return List.of(SQLITE);
        }
        return Stream.of(names.split(",")).map(String::trim).filter(name -> !name.isEmpty()).distinct()
            .map(TestDialects::named).toList();
    }

    private static DatabaseServer server(DialectTarget target) {
        return SERVERS.computeIfAbsent(target.name(), name -> {
            DatabaseServer server = new DatabaseServer(target, SHARED_HOST, sharedPort(target), ADMIN_USER, PASSWORD);
            createApplicationUser(server);
            return server;
        });
    }

    private static int sharedPort(DialectTarget target) {
        String port = System.getProperty(SHARED_PORT + target.name());
        if (port == null) {
            throw new IllegalStateException("The tests on " + target + " need the database server that Gradle starts: run "
                + "MODL_TEST_DIALECTS=" + target + " ./gradlew :backend:sqlTest");
        }
        return Integer.parseInt(port);
    }

    private static void createApplicationUser(DatabaseServer server) {
        server.execute(adminUrl(server), createUser(server.target(), APPLICATION_USER));
        if (server.target().dialect().isMysqlFamily()) {
            server.execute(adminUrl(server), "GRANT " + APPLICATION_PRIVILEGES + " ON " + TEST_DATABASES + ".* TO '" + APPLICATION_USER + "'@'%'");
        }
    }

    private static String createUser(DialectTarget target, String user) {
        if (target.dialect() == DatabaseDialect.POSTGRESQL) {
            return "DO $$ BEGIN CREATE ROLE " + user + " LOGIN PASSWORD '" + PASSWORD + "';"
                + " EXCEPTION WHEN duplicate_object OR unique_violation THEN NULL; END $$";
        }
        return "CREATE USER IF NOT EXISTS '" + user + "'@'%' IDENTIFIED BY '" + PASSWORD + "'";
    }

    private static String dropDatabase(DialectTarget target, String name) {
        return "DROP DATABASE " + name + (target.dialect() == DatabaseDialect.POSTGRESQL ? " WITH (FORCE)" : "");
    }

    private static String adminUrl(DatabaseServer server) {
        return server.url(server.target().dialect() == DatabaseDialect.POSTGRESQL ? "postgres" : "");
    }
}
