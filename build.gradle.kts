plugins {
    id("com.diffplug.spotless") version "8.12.0"
}

// Personal build: the upstream version and publishing plugins read the version from git history and publish
// to Discord/Gitea, which a plain source folder (no .git) cannot do. The version is fixed here instead.
project.version = "1.8.9"

repositories { mavenCentral() }

spotless {
    java {
        target("ornithe/src/**/*.java")
        googleJavaFormat("1.30.0").aosp()
        removeUnusedImports()
    }
}
