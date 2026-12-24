plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    id("app.cash.zipline") version "1.28.0"
}

version = "1.0.0"

kotlin {
    // The plugin itself is JavaScript. The JVM target only exists to run the tests.
    jvm()
    js {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            // The oldest interface the current Spotube releases accept, straight from Maven Central.
            implementation("org.spotube.spotube:plugin_interfaces:0.2.1")
            implementation("app.cash.zipline:zipline:1.28.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation("net.swiftzer.semver:semver:2.1.0")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

zipline {
    mainFunction.set("dev.spotube.jellyfin.main")
}

tasks.withType<Test>().configureEach {
    // Tests against a real server run only when one is given.
    listOf("JELLYFIN_URL", "JELLYFIN_USER", "JELLYFIN_PASSWORD").forEach { name ->
        System.getenv(name)?.let { environment(name, it) }
    }
    outputs.upToDateWhen { false }
}

tasks.register<Zip>("packagePlugin") {
    group = "distribution"
    description = "Builds build/distributions/jellyfin.smplug, the file Spotube installs."
    dependsOn("compileProductionExecutableKotlinJsZipline")
    archiveFileName.set("jellyfin.smplug")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from(layout.buildDirectory.dir("zipline/Production"))
    from("plugin.json", "logo.png", "LICENSE")
}
