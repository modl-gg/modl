package gg.modl.build.license

enum class ServerLibraryLicense(val text: String?, val modules: Set<String>) {
    APACHE_2_0("gson-Apache-2.0.txt", setOf(
        "com.bucket4j:bucket4j_jdk17-core",
        "com.github.slugify:slugify",
        "com.google.auto.value:auto-value-annotations",
        "com.google.code.findbugs:jsr305",
        "com.google.code.gson:gson",
        "com.google.errorprone:error_prone_annotations",
        "com.google.j2objc:j2objc-annotations",
        "com.zaxxer:HikariCP",
        "dev.cel:cel",
        "dev.cel:common",
        "dev.cel:compiler",
        "dev.cel:protobuf",
        "dev.cel:runtime",
        "dev.cel:v1alpha1",
        "jakarta.validation:jakarta.validation-api",
        "org.flywaydb:flyway-database-postgresql",
        "org.flywaydb:flyway-mysql",
        "org.jboss.logging:jboss-logging",
        "org.jspecify:jspecify",
    )),
    ANTLR("antlr-BSD-3-Clause.txt", setOf("org.antlr:antlr4-runtime")),
    CONCENTUS("concentus-BSD.txt", setOf("io.github.jaredmdobson:concentus")),
    LOGBACK("EPL-2.0.txt", setOf("ch.qos.logback:logback-classic", "ch.qos.logback:logback-core")),
    MARIADB_CONNECTOR("LGPL-2.1.txt", setOf("org.mariadb.jdbc:mariadb-java-client")),
    PROTOBUF("protobuf-BSD-3-Clause.txt", setOf("com.google.protobuf:protobuf-java", "com.google.protobuf:protobuf-java-util")),
    PROTOVALIDATE("protovalidate-Apache-2.0.txt", setOf("build.buf:protovalidate")),
    RE2J("re2j-BSD-3-Clause.txt", setOf("com.google.re2j:re2j")),
    SNAKEYAML("snakeyaml-Apache-2.0.txt", setOf("org.yaml:snakeyaml")),
    NO_NOTICE_REQUIRED(null, setOf(
        "com.github.peteroupc:datautilities",
        "com.github.peteroupc:numbers",
        "com.upokecenter:cbor",
        "org.reactivestreams:reactive-streams",
    ));

    companion object {
        fun textsByModule(): Map<String, String?> =
            entries.flatMap { license -> license.modules.map { it to license.text } }.toMap()
    }
}
