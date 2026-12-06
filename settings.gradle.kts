pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
        mavenCentral()
        exclusiveContent {
            forRepositories(
                maven("https://maven.kikugie.dev/releases"),
                maven("https://maven.kikugie.dev/snapshots")
            )
            filter {
                includeGroupAndSubgroups("dev.kikugie")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") }
            filter {
                includeGroupAndSubgroups("net.fabricmc")
                includeGroup("fabric-loom")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.ornithemc.net/releases") }
            filter {
                includeModule("io.github.gaming32", "signature-changer")
                includeGroupAndSubgroups("net.ornithemc")
                includeGroup("ploceus")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.wagyourtail.xyz/snapshots") }
            forRepository { maven("https://maven.wagyourtail.xyz/releases") }
            filter {
                includeGroupAndSubgroups("xyz.wagyourtail")
            }
        }
    }

    plugins {
        id("net.fabricmc.fabric-loom-remap") version(extra["loom_version"].toString())
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version("1.0.0")
    id("dev.kikugie.stonecutter") version(extra["stonecutter_version"].toString())
}

rootProject.name = "nyxel"

// The only target: Minecraft 1.8.9 on Ornithe (Fabric). Build with ./gradlew :ornithe:1.8.9:assemble
include(":ornithe")
stonecutter {
    create(":ornithe") {
        centralScript = "build.gradle.kts"
        versions("1.8.9")
    }
}
