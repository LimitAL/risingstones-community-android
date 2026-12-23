plugins { java }
repositories { mavenCentral() }
val oldAar = providers.gradleProperty("oldAar")
val newAar = providers.gradleProperty("newAar")
val unpackOld by tasks.registering(Copy::class) {
    from({ zipTree(oldAar.get()) }) { include("classes.jar") }
    into(layout.buildDirectory.dir("old"))
}
val unpackNew by tasks.registering(Copy::class) {
    from({ zipTree(newAar.get()) }) { include("classes.jar") }
    into(layout.buildDirectory.dir("new"))
}
dependencies {
    compileOnly(files(unpackOld.map { it.destinationDir.resolve("classes.jar") }).builtBy(unpackOld))
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.2.20")
}
tasks.register<JavaExec>("verifyOldConsumer") {
    dependsOn(tasks.classes, unpackNew)
    classpath = files(sourceSets.main.get().output, unpackNew.map { it.destinationDir.resolve("classes.jar") }) + configurations.runtimeClasspath.get()
    mainClass.set("fixture.LegacyConsumer")
}
