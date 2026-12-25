tasks.withType<Test>().configureEach {
    jvmArgs("-XX:TieredStopAtLevel=1")
}
