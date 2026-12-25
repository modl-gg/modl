package gg.modl.build.sql

import org.gradle.api.GradleException

enum class TestDatabaseEngine(
    val port: Int,
    val dataDirectory: String,
    val environment: Map<String, String>,
    val readinessCommand: List<String>,
    val serverArguments: List<String>,
) {
    MYSQL(
        port = 3306,
        dataDirectory = "/var/lib/mysql",
        environment = mapOf("MYSQL_ROOT_PASSWORD" to TestDatabaseLogin.PASSWORD),
        readinessCommand = listOf("mysqladmin", "ping", "--silent", "--host=127.0.0.1"),
        serverArguments = listOf("--innodb-doublewrite=OFF", "--max-connections=${TestDatabaseLogin.MAX_CONNECTIONS}"),
    ),
    MARIADB(
        port = 3306,
        dataDirectory = "/var/lib/mysql",
        environment = mapOf("MARIADB_ROOT_PASSWORD" to TestDatabaseLogin.PASSWORD),
        readinessCommand = listOf("mariadb-admin", "ping", "--silent", "--host=127.0.0.1"),
        serverArguments = listOf("--innodb-doublewrite=OFF", "--max-connections=${TestDatabaseLogin.MAX_CONNECTIONS}"),
    ),
    POSTGRESQL(
        port = 5432,
        dataDirectory = "/var/lib/postgresql/data",
        environment = mapOf("POSTGRES_USER" to TestDatabaseLogin.USER, "POSTGRES_PASSWORD" to TestDatabaseLogin.PASSWORD),
        readinessCommand = listOf("pg_isready", "--quiet", "--host=127.0.0.1", "--username=${TestDatabaseLogin.USER}"),
        serverArguments = listOf("-c", "max_connections=${TestDatabaseLogin.MAX_CONNECTIONS}"),
    );

    companion object {
        fun ofDatabase(name: String): TestDatabaseEngine = entries.firstOrNull { name.startsWith("${it.name.lowercase()}-") }
            ?: throw GradleException("the test database '$name' must be named <engine>-<version> with one of the engines ${entries.map { it.name.lowercase() }}")
    }
}

private object TestDatabaseLogin {
    const val USER = "root"
    const val PASSWORD = "modl-test"
    const val MAX_CONNECTIONS = 600
}
