package gg.modl.build.sql

import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.process.CommandLineArgumentProvider

class TestDatabasePort(private val database: TestDatabase, @get:Internal val server: Provider<TestDatabaseServer>) : CommandLineArgumentProvider {
    @get:Input
    val name: String get() = database.name

    @get:Input
    val image: String get() = database.image

    @get:Input
    val serverArguments: List<String> get() = database.engine.serverArguments

    override fun asArguments(): Iterable<String> = listOf("-Dmodl.test.port.${database.name}=${server.get().port}")
}
