package gg.modl.build.sql

import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

abstract class TestDatabaseSlots : BuildService<BuildServiceParameters.None> {
    companion object {
        const val TASKS_AT_ONCE = 2
    }
}
