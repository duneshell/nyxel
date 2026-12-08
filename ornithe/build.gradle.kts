import net.fabricmc.loom.task.RemapJarTask

plugins {
    id("java-library")
    id("net.fabricmc.fabric-loom-remap")
    id("ploceus") version "1.17.7"
}

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://maven.fabricmc.net/") }
        filter {
            includeGroup("net.fabricmc")
        }
    }
    maven("https://repo.spongepowered.org/maven")
}

group = "dev.nyxel"
version = rootProject.version

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// Jar name: nyxel1.8.9.jar (no loader or version suffix).
base.archivesName = "nyxel${project.name}"
tasks.withType<AbstractArchiveTask>().configureEach {
    archiveVersion.set("")
}

loom {
    mixin {
        useLegacyMixinAp = false
    }
}

// 1.8.9 runs on gen2 intermediary (Pylon). feather28-gen2.jar = gen2 ids + Feather build-28 names.
ploceus {
    setIntermediaryGeneration(2)
}

dependencies {
    minecraft("com.mojang:minecraft:${project.name}")
    mappings(files(rootProject.file("ornithe/feather28-gen2.jar")))

    modImplementation("net.fabricmc:fabric-loader:${rootProject.property("fabricloader")}")

    implementation("it.unimi.dsi:fastutil:8.5.15")
    compileOnly("io.github.llamalad7:mixinextras-common:${rootProject.property("mixinextras")}")
    annotationProcessor("io.github.llamalad7:mixinextras-common:${rootProject.property("mixinextras")}")
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("net.jqwik:jqwik:1.9.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // OpenGL comes from the game's own LWJGL 2 jars: the code is written against that API, and Pylon serves it on LWJGL 3 at run time.
}

tasks.processResources {
    // Read while the task is configured, into a local: neither `project` nor a script-level value may be reached from the
    // task's actions under Gradle's configuration cache.
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") {
        expand(mapOf("mod_version" to modVersion))
    }
}

tasks.test {
    useJUnitPlatform()
}

// Vanilla oracle: vanilla 1.8.9 and Nyxel run on the same generated inputs, outputs compared exactly. Run: gradlew :ornithe:1.8.9:oracle
val oracleSet = sourceSets.create("oracle") {
    compileClasspath += sourceSets.main.get().output + configurations.testCompileClasspath.get()
    runtimeClasspath += output + compileClasspath + configurations.testRuntimeClasspath.get()
}

tasks.register<Test>("oracle") {
    description = "Runs the vanilla oracle tests."
    group = "verification"
    testClassesDirs = oracleSet.output.classesDirs
    classpath = oracleSet.runtimeClasspath
    useJUnitPlatform()
    // jqwik tries per property: 10000 on CI, e.g. -Doracle.tries=1000000 for a long local run
    systemProperty("jqwik.tries.default", System.getProperty("oracle.tries") ?: "10000")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
        quiet { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
}

tasks.named("validateAccessWidener") {
    enabled = false
}

tasks.named<RemapJarTask>("remapJar") {
    archiveClassifier.set("")
}

val packageJar = tasks.register<Copy>("packageJar") {
    from(tasks.named<RemapJarTask>("remapJar").get().archiveFile)
    into("${rootProject.layout.buildDirectory.get()}/libs/${project.version}")
}

tasks.named("assemble") {
    dependsOn(packageJar)
}
