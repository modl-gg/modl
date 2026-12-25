package gg.modl.build.sql

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration

class TestDatabaseContainerTest {
    private val database = TestDatabase("postgresql-15", "Postgresql", "postgres:15")
    private val name = "modl-test-postgresql-15-42-1000"
    private val commands = mutableListOf<List<String>>()
    private val pauses = mutableListOf<Duration>()
    private var readyAfter = 1
    private var existing = ""
    private var runResult = DockerResult(0, "started", "")
    private var removalResult = DockerResult(0, "", "")
    private var interruptedDuringRemoval: Boolean? = null

    @Test
    fun theServerIsReachedOnlyFromThisMachineAndCarriesItsOwner() {
        assertEquals(49_153, container().start())

        val run = commands.single { it.first() == "run" }
        assertEquals("127.0.0.1::5432", run[run.indexOf("--publish") + 1])
        assertEquals("gg.modl.test-database.owner=here/42/1000", run[run.indexOf("--label") + 1])
        assertEquals(listOf("postgres:15", "-c", "max_connections=600"), run.takeLast(3))
    }

    @Test
    fun theFixedNameIsFreedBeforeTheStartAndAtTheEnd() {
        val container = container()

        container.start()
        container.close()
        container.close()

        assertEquals(listOf("ps", "rm", "run", "exec", "port", "rm"), commands.map { it.first() })
        assertEquals(listOf(name, name), removed())
        assertEquals(name, commands.single { it.first() == "run" }.let { it[it.indexOf("--name") + 1] })
    }

    @Test
    fun aStartThatWasCutOffIsStillRemovedAtTheEnd() {
        runResult = DockerResult(1, "", "no space left")
        val container = container()

        val failure = assertThrows<GradleException> { container.start() }
        container.close()

        assertTrue(failure.message!!.contains("postgresql-15"))
        assertTrue(failure.message!!.contains("no space left"))
        assertEquals(listOf(name, name), removed())
    }

    @Test
    fun aCancelledBuildStillRemovesItsServer() {
        val container = container()
        container.start()

        Thread.currentThread().interrupt()
        container.close()

        assertTrue(Thread.interrupted())
        assertEquals(false, interruptedDuringRemoval)
    }

    @Test
    fun aServerThatWasNeverStartedIsNotRemoved() {
        container().close()

        assertEquals(emptyList<List<String>>(), commands)
    }

    @Test
    fun aContainerThatIsAlreadyGoneIsNoFailure() {
        removalResult = DockerResult(1, "", "Error response from daemon: No such container: $name")

        assertEquals(49_153, container().start())
    }

    @Test
    fun aContainerThatCannotBeRemovedIsAFailure() {
        removalResult = DockerResult(1, "", "permission denied")

        assertThrows<GradleException> { container().start() }
    }

    @Test
    fun theServerIsAwaited() {
        readyAfter = 3

        container().start()

        assertEquals(2, pauses.size)
    }

    @Test
    fun theLogOfAServerThatNeverAnswersIsShown() {
        readyAfter = Int.MAX_VALUE

        val failure = assertThrows<GradleException> { container().start() }

        assertTrue(failure.message!!.contains("server log"))
    }

    @Test
    fun onlyTheContainersOfEndedBuildsOfThisHostAreRemovedBeforeAStart() {
        existing = listOf("ended here/7/500", "reused here/8/100", "running here/8/801", "elsewhere there/7/500", "foreign", "old 7")
            .joinToString("\n")

        container().start()

        assertEquals(listOf("ended", "reused", name), removed())
    }

    private fun removed() = commands.filter { it.first() == "rm" }.map { it.last() }

    private fun container() = TestDatabaseContainer(
        database,
        docker = { answer(it) },
        owner = TestDatabaseOwner("here", 42, 1_000),
        startOfProcess = { if (it == 8L) 800L else null },
        pause = { pauses += it },
    )

    private fun answer(arguments: List<String>): DockerResult {
        commands += arguments
        return when (arguments.first()) {
            "run" -> runResult
            "rm" -> removalResult.also { interruptedDuringRemoval = Thread.currentThread().isInterrupted }
            "ps" -> DockerResult(0, existing, "")
            "port" -> DockerResult(0, "127.0.0.1:49153", "")
            "logs" -> DockerResult(0, "server log", "")
            "exec" -> DockerResult(if (commands.count { it.first() == "exec" } >= readyAfter) 0 else 1, "", "")
            else -> DockerResult(0, "", "")
        }
    }
}
