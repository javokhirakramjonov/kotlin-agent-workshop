plugins {
    kotlin("jvm") version "2.4.21"
    application
}

repositories { mavenCentral() }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
}

kotlin { jvmToolchain(21) }

application { mainClass = "MainKt" }

// Let the running program read from the terminal (needed for the chat loop).
tasks.named<JavaExec>("run") { standardInput = System.`in` }
