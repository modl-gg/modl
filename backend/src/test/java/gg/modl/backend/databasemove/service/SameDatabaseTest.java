package gg.modl.backend.databasemove.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.selection.DatabaseLocation;
import org.junit.jupiter.api.Test;

class SameDatabaseTest {
    private static final String HOST = "127.0.0.1";
    private static final int MYSQL_PORT = 3306;
    private static final int POSTGRESQL_PORT = 5432;

    @Test
    void aMysqlDatabaseNamedInAnotherCaseIsTheSameDatabaseWhenTheServerIgnoresNameCase() {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "modl");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "Modl");

        assertThat(SameDatabase.at(target, current, SameDatabaseTest::serverIgnoresNameCase)).isTrue();
    }

    @Test
    void aMysqlDatabaseNamedInAnotherCaseIsAnotherDatabaseWhenTheServerComparesNamesExactly() {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "modl");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "MODL");

        assertThat(SameDatabase.at(target, current, SameDatabaseTest::serverComparesNamesExactly)).isFalse();
    }

    @Test
    void aMariadbDatabaseNamedInAnotherCaseOnTheSameServerIsTheSameDatabase() {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.MARIADB, HOST, MYSQL_PORT, "MODL");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.MARIADB, HOST, MYSQL_PORT, "modl");

        assertThat(SameDatabase.at(target, current, SameDatabaseTest::serverIgnoresNameCase)).isTrue();
    }

    @Test
    void aPostgresqlDatabaseNamedInAnotherCaseIsAnotherDatabase() {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.POSTGRESQL, HOST, POSTGRESQL_PORT, "modl");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.POSTGRESQL, HOST, POSTGRESQL_PORT, "Modl");

        assertThat(SameDatabase.at(target, current, SameDatabaseTest::serverIgnoresNameCase)).isFalse();
    }

    @Test
    void anotherMysqlDatabaseOnTheSameServerIsAnotherDatabase() {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "modl");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.MYSQL, HOST, MYSQL_PORT, "modl_copy");

        assertThat(SameDatabase.at(target, current, SameDatabaseTest::serverIgnoresNameCase)).isFalse();
    }

    @Test
    void anAddressAndItsIpv4MappedFormAreTheSameServer() {
        assertThat(sameServer("127.0.0.1", "::ffff:127.0.0.1")).isTrue();
    }

    @Test
    void twoAddressesAreTwoServers() {
        assertThat(sameServer("192.0.2.10", "192.0.2.11")).isFalse();
    }

    @Test
    void aHostThatCannotBeResolvedIsAnotherServer() {
        assertThat(sameServer("127.0.0.1", "[::1")).isFalse();
    }

    private static boolean sameServer(String currentHost, String targetHost) {
        DatabaseLocation current = new DatabaseLocation(DatabaseDialect.POSTGRESQL, currentHost, POSTGRESQL_PORT, "modl");
        DatabaseLocation target = new DatabaseLocation(DatabaseDialect.POSTGRESQL, targetHost, POSTGRESQL_PORT, "modl");
        return SameDatabase.at(target, current, SameDatabaseTest::serverComparesNamesExactly);
    }

    private static boolean serverIgnoresNameCase() {
        return true;
    }

    private static boolean serverComparesNamesExactly() {
        return false;
    }
}
