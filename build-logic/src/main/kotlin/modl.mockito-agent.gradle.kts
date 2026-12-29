import gg.modl.build.jvm.JavaAgentArgument
import gg.modl.build.version.library
import gg.modl.build.version.versionCatalog

plugins {
    id("modl.java")
}

val mockitoAgent = configurations.dependencyScope("mockitoAgent")
val mockitoAgentClasspath = configurations.resolvable("mockitoAgentClasspath") {
    extendsFrom(mockitoAgent.get())
    shouldResolveConsistentlyWith(configurations.testRuntimeClasspath.get())
}

dependencies {
    mockitoAgent(versionCatalog.library("mockito-core")) {
        isTransitive = false
    }
}

tasks.withType<Test>().configureEach {
    jvmArgumentProviders.add(JavaAgentArgument(mockitoAgentClasspath.get()))
}
