import gg.modl.build.buildSwitch
import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.ModlRepositories
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.jar.ModuleHost
import gg.modl.build.jar.VerifyJarEntries
import gg.modl.build.license.LegalNotices
import gg.modl.build.license.VerifyLibraryLicenses
import gg.modl.build.payload.EmbeddedPayloadArchive
import gg.modl.build.payload.EmbeddedPayloadIndex
import gg.modl.build.release.releasePolicy
import gg.modl.build.sql.PrepareJooqCodegenDatabase
import gg.modl.build.sql.TestDatabase
import gg.modl.build.sql.TestDatabasePort
import gg.modl.build.sql.TestDatabaseSelection
import gg.modl.build.sql.TestDatabaseServer
import gg.modl.build.sql.TestDatabaseSlots
import gg.modl.build.sql.VerifyMigrationParity
import gg.modl.build.testing.TestForks
import gg.modl.build.version.VerifyVersionsEqual
import gg.modl.build.version.resolvedVersionOf
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jooq.meta.jaxb.MatcherTransformType

plugins {
    id("modl.java")
    id("modl.mockito-agent")
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.jooq.codegen)
}

group = "gg.modl.backend"
description = "modl server"

modlJava {
    host = ModuleHost.SERVER
    release = providers.gradleProperty("modl.serverJava").map(String::toInt)
    unmarkedPackages.add("gg.modl.backend.database.jooq")
}

base {
    archivesName = "modl-server"
}

val jooqCodegenMigrator = configurations.dependencyScope("jooqCodegenMigrator")
val jooqCodegenMigratorClasspath = configurations.resolvable("jooqCodegenMigratorClasspath") {
    extendsFrom(jooqCodegenMigrator.get())
}

dependencies {
    val springBoot = platform(libs.spring.boot.dependencies)
    implementation(springBoot)
    annotationProcessor(springBoot)

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.mail)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.jooq)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.mysql)
    implementation(libs.flyway.database.postgresql)
    implementation(libs.sqlite.jdbc)
    runtimeOnly(libs.mysql.connector.j)
    runtimeOnly(libs.mariadb.java.client)
    runtimeOnly(libs.postgresql)
    jooqCodegen(libs.sqlite.jdbc)
    jooqCodegenMigrator(springBoot)
    jooqCodegenMigrator(libs.flyway.core)
    jooqCodegenMigrator(libs.sqlite.jdbc)

    implementation(libs.bucket4j.core)
    implementation(libs.httpclient5)
    implementation(libs.concentus)

    implementation(platform(libs.aws.sdk.bom))
    implementation(libs.aws.sdk.s3) {
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
    }

    implementation(libs.webauthn.server.core)
    implementation(libs.bcprov)
    compileOnly(libs.jackson2.core)

    implementation(project(":proto"))
    implementation(project(":proto:proto-panel"))
    implementation(project(":libs:address-scope"))
    implementation(project(":libs:command-redaction"))
    implementation(project(":libs:update-protocol"))
    implementation(project(":libs:replay-format"))
    implementation(project(":libs:voice-format"))
    implementation(project(":libs:chat-rules"))
    implementation(libs.re2j)
    implementation(libs.protobuf.java.util)
    implementation(libs.protovalidate)

    implementation(libs.caffeine)
    implementation(libs.slugify)

    compileOnly(libs.jakarta.xml.bind.api) {
        because("jOOQ's Settings carry JAXB annotations that javac reads while compiling against them")
    }
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    testImplementation(testFixtures(project(":proto")))
    testImplementation(testFixtures(project(":libs:update-protocol")))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.security.test)
    testImplementation(libs.gson)
    testRuntimeOnly(libs.mysql.connector.j)
    testRuntimeOnly(libs.mariadb.java.client)
    testRuntimeOnly(libs.postgresql)
    testRuntimeOnly(libs.junit.platform.launcher)

    constraints {
        implementation(libs.guava) {
            because("protovalidate pulls a Guava older than 33.7.2, affected by GHSA-xxph-c9ww-hj94")
        }
        implementation(libs.cbor) {
            because("webauthn-server-core asks for a version range, which would change what a release ships without a commit")
        }
    }
}

val repositoryRoot = layout.settingsDirectory

val nativeAccessAttribute = "Enable-Native-Access" to "ALL-UNNAMED"

tasks.withType<Jar>().configureEach {
    manifest {
        attributes("Implementation-Title" to "modl server", "Implementation-Version" to project.version.toString())
        attributes(mapOf(nativeAccessAttribute))
    }
    metaInf {
        LegalNotices.metaInf(this, repositoryRoot)
    }
}

val migrationRoot = layout.projectDirectory.dir("src/main/resources/db/migration")
val sqliteMigrations = migrationRoot.dir("sqlite")
val jooqCodegenDatabase = layout.buildDirectory.file("jooq/codegen.db")
val jooqGeneratedSources = layout.buildDirectory.dir("generated/sources/jooq/main")
val migrationHistoryTable = "modl_schema_history"
val modlNamePattern = "modl_(.*)"

val prepareJooqCodegenDatabase = tasks.register<PrepareJooqCodegenDatabase>("prepareJooqCodegenDatabase") {
    migrations = sqliteMigrations
    historyTable = migrationHistoryTable
    migratorClasspath.from(jooqCodegenMigratorClasspath)
    database = jooqCodegenDatabase
}

jooq {
    configuration {
        jdbc {
            driver = "org.sqlite.JDBC"
            url = "jdbc:sqlite:" + jooqCodegenDatabase.get().asFile.absolutePath
        }
        generator {
            database {
                name = "org.jooq.meta.sqlite.SQLiteDatabase"
                excludes = "$migrationHistoryTable|sqlite_.*"
                forcedTypes {
                    forcedType {
                        userType = "java.time.Instant"
                        converter = "gg.modl.backend.database.InstantMillisConverter"
                        includeExpression = ".*_at"
                        includeTypes = "BIGINT"
                    }
                    forcedType {
                        name = "BIGINT"
                        includeExpression = "(.*\\.)?modl_(chat_logs|command_logs|audit_logs|voice_logs|live_outcomes)\\.id"
                    }
                }
            }
            strategy {
                matchers {
                    tables {
                        table {
                            expression = modlNamePattern
                            tableClass {
                                transform = MatcherTransformType.PASCAL
                                expression = "\$1"
                            }
                            tableIdentifier {
                                transform = MatcherTransformType.UPPER
                                expression = "\$1"
                            }
                            recordClass {
                                transform = MatcherTransformType.PASCAL
                                expression = "\$1_Record"
                            }
                        }
                    }
                    indexes {
                        index {
                            expression = modlNamePattern
                            keyIdentifier {
                                transform = MatcherTransformType.UPPER
                                expression = "\$1"
                            }
                        }
                    }
                    primaryKeys {
                        primaryKey {
                            expression = "pk_$modlNamePattern"
                            keyIdentifier {
                                transform = MatcherTransformType.UPPER
                                expression = "pk_\$1"
                            }
                        }
                    }
                    uniqueKeys {
                        uniqueKey {
                            expression = modlNamePattern
                            keyIdentifier {
                                transform = MatcherTransformType.UPPER
                                expression = "\$1"
                            }
                        }
                    }
                    foreignKeys {
                        foreignKey {
                            expression = modlNamePattern
                            keyIdentifier {
                                transform = MatcherTransformType.UPPER
                                expression = "\$1"
                            }
                        }
                    }
                }
            }
            generate {
                isRecords = true
                isPojos = false
                isDaos = false
                isComments = false
                isGeneratedAnnotation = false
                isImplicitJoinPathsToOne = false
                isImplicitJoinPathsToMany = false
                isImplicitJoinPathsManyToMany = false
            }
            target {
                packageName = "gg.modl.backend.database.jooq"
                directory = jooqGeneratedSources.get().asFile.absolutePath
            }
        }
    }
}

tasks.named("jooqCodegen") {
    dependsOn(prepareJooqCodegenDatabase)
    inputs.dir(sqliteMigrations).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(jooqCodegenDatabase).withPathSensitivity(PathSensitivity.NONE)
    outputs.dir(jooqGeneratedSources)
}

sourceSets.main {
    java.srcDir(tasks.named("jooqCodegen"))
}

val serverWithoutPanel = files(sourceSets.main.get().output.classesDirs, tasks.processResources)

sourceSets.test {
    compileClasspath = serverWithoutPanel + configurations.testCompileClasspath.get()
    runtimeClasspath = output + serverWithoutPanel + configurations.testRuntimeClasspath.get()
}

val verifyMigrationParity = tasks.register<VerifyMigrationParity>("verifyMigrationParity") {
    dialectFolders.from(listOf("sqlite", "mysql", "postgresql").map { migrationRoot.dir(it) })
    report = layout.buildDirectory.file("verify-migrations/parity.txt")
}

val verifyJooqVersion = tasks.register<VerifyVersionsEqual>("verifyJooqVersion") {
    description = "Fails when the jOOQ code generator and the jOOQ runtime are different versions"
    subject = "org.jooq:jooq on the runtime classpath"
    expectedVersion = libs.versions.jooq
    actualVersion = configurations.runtimeClasspath.flatMap { it.resolvedVersionOf("org.jooq", "jooq") }
    reason = "the generated code and the runtime must come from the same jOOQ release"
}

val sqlTestTag = "sql"
val httpTestTag = "http"
val fullSizeTestTag = "full-size"
val verificationGroup = "verification"
val testResources = layout.projectDirectory.dir("src/test/resources/gg/modl/backend/support")
val testDatabases = TestDatabase.parseAll(providers.fileContents(testResources.file("sql/external-databases.txt")).asText.get())
val testDatabaseSelection = TestDatabaseSelection.of(
    testDatabases,
    names = providers.environmentVariable(TestDatabaseSelection.NAMES_VARIABLE).orNull,
    all = providers.environmentVariable(TestDatabaseSelection.ALL_VARIABLE).map { it.toBoolean() }.getOrElse(false),
)
val repositoryFilesOfTests = providers.fileContents(testResources.file("repository-files.txt")).asText.get()
    .lines().filter { it.isNotBlank() }.map { repositoryRoot.file(it) }
val testForks = TestForks.of(providers)

fun Test.runOn(dialect: String, httpDialect: String = "") {
    inputs.property("dialect", dialect)
    inputs.property("httpDialect", httpDialect)
    environment(TestDatabaseSelection.ALL_VARIABLE, "")
    environment(TestDatabaseSelection.NAMES_VARIABLE, dialect)
    environment("MODL_TEST_HTTP_DIALECT", httpDialect)
}

fun Test.runTaggedTests(tag: String) {
    group = verificationGroup
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags(tag) }
    mustRunAfter(tasks.test)
}

tasks.withType<Test>().configureEach {
    inputs.dir("src").withPropertyName("sourcesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(repositoryFilesOfTests).withPropertyName("repositoryFilesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging {
        events("failed", "skipped")
        exceptionFormat = TestExceptionFormat.FULL
        showStandardStreams = false
    }
}

tasks.test {
    runOn(TestDatabaseSelection.SQLITE)
    useJUnitPlatform { excludeTags(fullSizeTestTag) }
    maxParallelForks = testForks.get()
}

val sqliteSqlTest = tasks.register<Test>("sqlTestSqlite") {
    description = "Runs only the SQL contract tests on SQLite, the full-size ones included"
    runTaggedTests(sqlTestTag)
    runOn(TestDatabaseSelection.SQLITE)
    maxParallelForks = testForks.get()
}

val sqliteFullSizeTest = tasks.register<Test>("sqliteFullSizeTest") {
    description = "Runs the full-size SQL contract tests on SQLite, which the test task leaves out"
    runTaggedTests(fullSizeTestTag)
    runOn(TestDatabaseSelection.SQLITE)
}

val testDatabaseSlots = gradle.sharedServices.registerIfAbsent("testDatabaseSlots", TestDatabaseSlots::class) {
    maxParallelUsages = TestDatabaseSlots.TASKS_AT_ONCE
}

val externalDatabaseTests = testDatabases.associateWith { database ->
    val server = gradle.sharedServices.registerIfAbsent("testDatabase${database.taskSuffix}", TestDatabaseServer::class) {
        parameters.database = database
    }
    val useServer: Test.() -> Unit = {
        usesService(server)
        usesService(testDatabaseSlots)
        jvmArgumentProviders.add(TestDatabasePort(database, server))
    }
    val sqlTest = tasks.register<Test>("sqlTest${database.taskSuffix}") {
        description = "Runs the SQL contract tests on ${database.name}, the full-size ones included"
        runTaggedTests(sqlTestTag)
        runOn(database.name)
        useServer()
        maxParallelForks = testForks.get()
    }
    val httpTest = tasks.register<Test>("httpTest${database.taskSuffix}") {
        description = "Runs the HTTP integration tests in-process on ${database.name}"
        runTaggedTests(httpTestTag)
        runOn(TestDatabaseSelection.SQLITE, httpDialect = database.name)
        useServer()
        mustRunAfter(sqlTest)
    }
    listOf(sqlTest, httpTest)
}

tasks.register("sqlTest") {
    group = verificationGroup
    description = "Runs only the SQL contract tests, on the databases ${TestDatabaseSelection.NAMES_VARIABLE} or " +
        "${TestDatabaseSelection.ALL_VARIABLE} select (SQLite by default)"
    if (testDatabaseSelection.sqlite) dependsOn(sqliteSqlTest)
    dependsOn(testDatabaseSelection.external.map { "sqlTest${it.taskSuffix}" })
}

tasks.check {
    dependsOn(testDatabaseSelection.external.flatMap { externalDatabaseTests.getValue(it) })
    if (testDatabaseSelection.complete) dependsOn(sqliteFullSizeTest)
}

val skipPanel = providers.buildSwitch("modl.skipPanel").get()
val panelPrebuilt = providers.buildSwitch("modl.panelPrebuilt").get()

val panelDist = repositoryRoot.dir("panel/dist")
val npmExecutable = if (providers.systemProperty("os.name").get().lowercase().contains("windows")) "npm.cmd" else "npm"
val npmManifests = listOf(
    "package.json",
    "package-lock.json",
    "panel/package.json",
).map { repositoryRoot.file(it) }
val panelCompilerBase = repositoryRoot.file("tsconfig.strict.json")
val panelSources = listOf("panel", "proto/gen/ts").map { module ->
    fileTree(repositoryRoot.dir(module)) {
        exclude("**/node_modules/**", "dist/**")
    }
}

val installPanelDependencies = tasks.register<Exec>("installPanelDependencies") {
    group = "build"
    description = "Installs the npm workspace dependencies the panel build needs"
    workingDir(repositoryRoot)
    commandLine(npmExecutable, "ci")
    inputs.files(npmManifests).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(repositoryRoot.file("node_modules/.package-lock.json"))
}

val gitHeadCommit = providers.exec {
    workingDir(repositoryRoot.asFile)
    commandLine("git", "rev-parse", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }

val buildPanel = tasks.register<Exec>("buildPanel") {
    group = "build"
    description = "Builds the panel single-page app into panel/dist"
    dependsOn(installPanelDependencies)
    workingDir(repositoryRoot)
    commandLine(npmExecutable, "run", "build")
    inputs.property("sourceCommit", providers.environmentVariable("MODL_SOURCE_COMMIT").orElse(gitHeadCommit))
    inputs.property("sourceRepository", providers.environmentVariable("MODL_SOURCE_REPOSITORY").orElse(""))
    inputs.files(npmManifests).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(panelSources).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(panelCompilerBase).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(panelDist)
}

val requirePanelBuild = tasks.register("requirePanelBuild") {
    description = "Fails when the panel build output is missing"
    val panelIndex = panelDist.file("index.html").asFile
    if (!panelPrebuilt) dependsOn(buildPanel)
    doLast {
        if (!panelIndex.isFile) {
            throw GradleException("The panel build output is missing ($panelIndex). Build the panel first, or pass -Pmodl.skipPanel to build without it.")
        }
    }
}

val panelResources = tasks.register<Sync>("panelResources") {
    description = "Collects the panel files the server serves, apart from the resources so that no test depends on them"
    dependsOn(requirePanelBuild)
    into(layout.buildDirectory.dir("panel-resources"))
    from(if (panelPrebuilt) panelDist else buildPanel) {
        into("static")
        exclude("**/*.map")
    }
}

if (!skipPanel) {
    sourceSets.main {
        output.dir(panelResources)
    }
}

val embeddedRuntimeClasspath = configurations.resolvable(ModlRepositories.EMBEDDED_RUNTIME_CLASSPATH) {
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    attributes.addAllLater(configurations.runtimeClasspath.get().attributes)
    exclude(group = "org.slf4j", module = "jul-to-slf4j")
}

val embeddedPayloadIndex = tasks.register<EmbeddedPayloadIndex>("embeddedPayloadIndex") {
    packedFiles.from(tasks.jar)
    librariesOf(embeddedRuntimeClasspath)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-index")
}

val packedProjectLibraries = embeddedRuntimeClasspath.map { classpath ->
    classpath.incoming.artifactView {
        componentFilter { it is ProjectComponentIdentifier }
    }.files
}

val panelEntries = listOf("static/index.html", "static/third-party-licenses.md")
val embeddedServiceEntries = listOf("META-INF/services/org.apache.juli.logging.Log")

val verifyServerJar = tasks.register<VerifyJarEntries>("verifyServerJar") {
    group = "verification"
    description = "Fails when the plain server jar lacks the panel, the legal notices, or the service files the embedded server depends on"
    archive = tasks.jar.flatMap { it.archiveFile }
    requiredEntries.addAll(embeddedServiceEntries)
    if (!skipPanel) requiredEntries.addAll(panelEntries)
    requireLegalNotices(repositoryRoot)
    requiredManifestAttributes.put(nativeAccessAttribute.first, nativeAccessAttribute.second)
    report = layout.buildDirectory.file("verify-jar/server-jar.txt")
}

val verifyServerBootJar = tasks.register<VerifyJarEntries>("verifyServerBootJar") {
    group = "verification"
    description = "Fails when the standalone server jar lacks the panel, the legal notices, or the native access manifest attribute"
    archive = tasks.bootJar.flatMap { it.archiveFile }
    if (!skipPanel) requiredEntries.addAll(panelEntries.map { "BOOT-INF/classes/$it" })
    requireLegalNotices(repositoryRoot)
    requiredManifestAttributes.put(nativeAccessAttribute.first, nativeAccessAttribute.second)
    report = layout.buildDirectory.file("verify-jar/server-boot-jar.txt")
}

val verifyLibraryLicenses = tasks.register<VerifyLibraryLicenses>("verifyLibraryLicenses") {
    group = "verification"
    description = "Fails when a library of the server has neither a license file in its jar nor a text in ${LegalNotices.LICENSE_TEXTS}"
    librariesOf(embeddedRuntimeClasspath)
    licenseTexts = LegalNotices.licenseTexts(repositoryRoot)
    report = layout.buildDirectory.file("verify-licenses/server-libraries.txt")
}

tasks.jar {
    entryCompression = ZipEntryCompression.STORED
}

tasks.bootJar {
    finalizedBy(verifyServerBootJar)
}

tasks.check {
    dependsOn(verifyServerJar, verifyServerBootJar, verifyLibraryLicenses, verifyMigrationParity, verifyJooqVersion)
}

val generateReleaseBuild = tasks.register<WriteProperties>("generateReleaseBuild") {
    group = "build"
    description = "Writes the release version and the oldest version it upgrades from into the server's resources"
    destinationFile = layout.buildDirectory.file("generated/release-build/build.properties")
    property("version", project.version.toString())
    property("minUpgradeFrom", releasePolicy().map { it.minUpgradeFrom })
}

tasks.processResources {
    from(generateReleaseBuild) {
        into("gg/modl/backend/update")
    }
}

val embeddedPayloadDirectory = layout.buildDirectory.dir("embedded")

val embeddedPayload = tasks.register<Sync>("embeddedPayload") {
    group = "build"
    description = "Assembles the embedded server payload into build/embedded: the server's own jars and the index of " +
        "the libraries the plugin downloads from Maven Central"
    dependsOn(verifyServerJar)
    duplicatesStrategy = DuplicatesStrategy.FAIL
    into(embeddedPayloadDirectory)
    into(EmbeddedPayloadArchive.LIBRARY_DIRECTORY) {
        from(tasks.jar)
        from(packedProjectLibraries)
    }
    from(embeddedPayloadIndex)
}

val embeddedReleaseZip = tasks.register<Zip>("embeddedReleaseZip") {
    group = "build"
    description = "Packs the embedded server payload as modl-embedded-<version>.zip, which the plugin downloads on its " +
        "first embedded start and installs on Update now"
    archiveFileName = "modl-embedded-${project.version}.zip"
    destinationDirectory = layout.buildDirectory.dir("release")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from(embeddedPayload)
}

configurations.consumable("embeddedServerElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.EMBEDDED_SERVER)
    }
    outgoing.artifact(embeddedReleaseZip)
}

configurations.consumable("releaseJarElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
    outgoing.artifact(tasks.bootJar)
    outgoing.artifact(embeddedReleaseZip)
}
