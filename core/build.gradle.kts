import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
}

// The rules the phone and the PC must agree on: what counts as a listen, Aura ranks and stats,
// finding a song's file. Plain Kotlin, no Android.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Annotations only: the phone's database is built from these classes.
    api(libs.room.common)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
