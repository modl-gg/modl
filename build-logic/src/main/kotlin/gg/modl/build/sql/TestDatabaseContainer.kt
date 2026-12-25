package gg.modl.build.sql

import org.gradle.api.GradleException
import java.time.Duration

class TestDatabaseContainer(
    private val database: TestDatabase,
    private val docker: DockerCommands,
    private val owner: TestDatabaseOwner,
    private val startOfProcess: (Long) -> Long?,
    private val pause: (Duration) -> Unit,
) {
    private val name = "modl-test-${database.name}-${owner.process}-${owner.startedAt}"
    private var created = false

    fun start(): Int {
        removeContainersOfEndedBuilds()
        remove(name)
        created = true
        output(runArguments())
        awaitReady()
        return publishedPort()
    }

    fun close() {
        val cancelled = Thread.interrupted()
        try {
            if (created) remove(name)
            created = false
        } finally {
            if (cancelled) Thread.currentThread().interrupt()
        }
    }

    private fun runArguments(): List<String> {
        val engine = database.engine
        return listOf("run", "--detach", "--name", name, "--label", "$OWNER_LABEL=${owner.label}") +
            listOf("--publish", "$LOOPBACK::${engine.port}", "--tmpfs", "${engine.dataDirectory}:rw") +
            engine.environment.flatMap { (variable, value) -> listOf("--env", "$variable=$value") } +
            database.image + engine.serverArguments
    }

    private fun awaitReady() {
        val attempts = START_BUDGET.toMillis() / POLL_INTERVAL.toMillis()
        for (attempt in 1..attempts) {
            if (docker.run(listOf("exec", name) + database.engine.readinessCommand).exitValue == 0) return
            pause(POLL_INTERVAL)
        }
        val log = docker.run(listOf("logs", "--tail", LOG_LINES, name))
        throw GradleException("${database.image} was not ready after ${START_BUDGET.toSeconds()} seconds:\n${log.output}\n${log.errors}")
    }

    private fun publishedPort(): Int {
        val address = output(listOf("port", name, "${database.engine.port}/tcp")).lines().first()
        return address.substringAfterLast(':').toIntOrNull()
            ?: throw GradleException("docker published ${database.image} at '$address', which names no port")
    }

    private fun removeContainersOfEndedBuilds() {
        output(listOf("ps", "--all", "--filter", "label=$OWNER_LABEL", "--format", "{{.Names}} {{.Label \"$OWNER_LABEL\"}}"))
            .lines().filter { isOfAnEndedBuild(it.substringAfter(' ')) }
            .forEach { remove(it.substringBefore(' ')) }
    }

    private fun isOfAnEndedBuild(label: String): Boolean {
        val other = TestDatabaseOwner.parse(label) ?: return false
        return other.host == owner.host && other.hasEnded(startOfProcess)
    }

    private fun remove(container: String) {
        val removal = docker.run(listOf("rm", "--force", "--volumes", container))
        if (removal.exitValue != 0 && NO_SUCH_CONTAINER !in removal.errors) throw failure("rm", removal)
    }

    private fun output(arguments: List<String>): String {
        val result = docker.run(arguments)
        if (result.exitValue != 0) throw failure(arguments.first(), result)
        return result.output
    }

    private fun failure(command: String, result: DockerResult) =
        GradleException("The tests on ${database.name} need Docker, but docker $command failed: ${result.errors}")

    companion object {
        const val OWNER_LABEL = "gg.modl.test-database.owner"
        private const val NO_SUCH_CONTAINER = "No such container"
        private const val LOOPBACK = "127.0.0.1"
        private const val LOG_LINES = "40"
        private val START_BUDGET = Duration.ofMinutes(2)
        private val POLL_INTERVAL = Duration.ofMillis(200)
    }
}
