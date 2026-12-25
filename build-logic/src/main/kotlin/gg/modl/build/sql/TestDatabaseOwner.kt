package gg.modl.build.sql

import java.net.InetAddress
import java.net.UnknownHostException
import java.util.UUID
import kotlin.math.abs

data class TestDatabaseOwner(val host: String, val process: Long, val startedAt: Long) {
    val label: String get() = listOf(host, process, startedAt).joinToString(SEPARATOR)

    fun hasEnded(startOf: (Long) -> Long?): Boolean {
        val running = startOf(process) ?: return true
        return UNKNOWN_START !in listOf(running, startedAt) && abs(running - startedAt) > CLOCK_TOLERANCE_SECONDS
    }

    companion object {
        private const val SEPARATOR = "/"
        private const val CLOCK_TOLERANCE_SECONDS = 5L
        private const val UNKNOWN_START = 0L

        fun parse(label: String): TestDatabaseOwner? {
            val parts = label.split(SEPARATOR)
            if (parts.size != 3) return null
            return TestDatabaseOwner(parts[0], parts[1].toLongOrNull() ?: return null, parts[2].toLongOrNull() ?: return null)
        }

        fun ofThisBuild(): TestDatabaseOwner {
            val process = ProcessHandle.current().pid()
            return TestDatabaseOwner(hostName(), process, startOfProcess(process) ?: UNKNOWN_START)
        }

        fun startOfProcess(process: Long): Long? = ProcessHandle.of(process)
            .map { it.info().startInstant().map { start -> start.epochSecond }.orElse(UNKNOWN_START) }
            .orElse(null)

        private fun hostName(): String = try {
            InetAddress.getLocalHost().hostName
        } catch (_: UnknownHostException) {
            UUID.randomUUID().toString()
        }
    }
}
