package gg.modl.build.sql

import org.gradle.api.provider.Property
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

abstract class TestDatabaseServer : BuildService<TestDatabaseServer.Parameters>, AutoCloseable {
    interface Parameters : BuildServiceParameters {
        val database: Property<TestDatabase>
    }

    private val container by lazy {
        TestDatabaseContainer(
            database = parameters.database.get(),
            docker = DockerCli(),
            owner = TestDatabaseOwner.ofThisBuild(),
            startOfProcess = { TestDatabaseOwner.startOfProcess(it) },
            pause = { Thread.sleep(it.toMillis()) },
        )
    }

    val port: Int by lazy { container.start() }

    override fun close() = container.close()
}
