import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
}

/**
 * Release signing, read from `keystore.properties` in the project root (gitignored) or from
 * environment variables of the same names, so no secret is ever committed. Without them a
 * release APK isn't built at all: checkRelease (below) stops it.
 */
val signingProps =
    Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.isFile) file.inputStream().use(::load)
    }

fun signingValue(key: String): String? = signingProps.getProperty(key) ?: System.getenv(key)

val releaseKeystore = signingValue("MOMENTA_KEYSTORE")?.let(rootProject::file)?.takeIf { it.isFile }

android {
    namespace = "io.github.gativrek.momenta"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.gativrek.momenta"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = signingValue("MOMENTA_KEYSTORE_PASSWORD")
                keyAlias = signingValue("MOMENTA_KEY_ALIAS")
                keyPassword = signingValue("MOMENTA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The theme, compiled into the PC app too.
    sourceSets.getByName("main").kotlin.srcDir("$rootDir/shared-ui")

    // The old schemas, for testing migrations on a device.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    testOptions {
        // JVM unit tests run against android.jar stubs. Return defaults instead of throwing so
        // pure mapping code that touches Media3/Bundle classes can still be tested without Robolectric.
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
    }

    lint {
        // No new warnings, ever: any lint warning fails the build.
        warningsAsErrors = true
        abortOnError = true
        // Version-bump nags depend on what the machine's SDK knows about (CI's is newer than
        // a dev box's), so they'd make the build flaky. Upgrade deliberately instead.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

// Make the documented check command (`./gradlew lint test assembleDebug`) include ktlint.
tasks.named("lint") { dependsOn("ktlintCheck", ":core:ktlintCheck", ":desktop:ktlintCheck") }

/*
 * Release check: Obtainium (and Android itself) only update the installed app if every
 * release has a higher versionName and versionCode than the last, is tagged v<versionName>,
 * and is signed with the same key. Packaging a release APK fails if any of that is off.
 * Debug builds, tests and lint (all CI runs) are not affected.
 */
val releaseCertSha256 = "e0daa244a200b09a40eee56dc6628fd29b755e7d21eb40caa83085b74298ad2c"

fun git(vararg args: String): String =
    providers
        .exec {
            commandLine("git", *args)
            isIgnoreExitValue = true
        }.standardOutput.asText
        .get()
        .trim()

fun semver(text: String): List<Int>? =
    Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")
        .matchEntire(text)
        ?.groupValues
        ?.drop(1)
        ?.map(String::toInt)

val semverOrder =
    Comparator<List<Int>> { a, b -> a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0 }

/** Every problem with releasing this build, empty if there are none. Worked out at configuration time. */
val releaseProblems: List<String> =
    run {
        val problems = mutableListOf<String>()
        val name = android.defaultConfig.versionName.orEmpty()
        val code = android.defaultConfig.versionCode ?: 0
        val tag = "v$name"
        if (semver(name) == null) problems += "versionName \"$name\" must look like 1.2.3."

        // Signing: the same key as every earlier release.
        val keystore = releaseKeystore
        val storePassword = signingValue("MOMENTA_KEYSTORE_PASSWORD")
        if (keystore == null || storePassword.isNullOrEmpty()) {
            problems += "No release key: fill in keystore.properties (see README)."
        } else {
            val sha256 =
                runCatching {
                    val store = KeyStore.getInstance(keystore, storePassword.toCharArray())
                    val cert = store.getCertificate(signingValue("MOMENTA_KEY_ALIAS")) ?: error("no such key alias")
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(cert.encoded)
                        .joinToString("") { "%02x".format(it) }
                }
            sha256.exceptionOrNull()?.let { problems += "Couldn't read the release key: ${it.message}" }
            sha256.getOrNull()?.takeIf { it != releaseCertSha256 }?.let {
                problems +=
                    "keystore.properties points at a different key ($it). Updates only install over a release signed with $releaseCertSha256."
            }
        }

        // Versions: higher than the last release, or a rebuild of exactly the tagged commit.
        val tags = git("tag", "--list", "v*").lines().filter { semver(it) != null }
        val atHead = git("tag", "--points-at", "HEAD").lines()
        if (tag in tags) {
            if (tag !in atHead) {
                problems += "$tag is already released from another commit. Raise versionName and versionCode."
            } else if (git("status", "--porcelain", "--untracked-files=no").isNotEmpty()) {
                problems += "Rebuilding $tag with uncommitted changes: the APK wouldn't match the tag."
            }
        } else {
            val latest = tags.maxWithOrNull(compareBy(semverOrder) { semver(it)!! })
            if (latest != null) {
                val ours = semver(name)
                if (ours != null && semverOrder.compare(ours, semver(latest)!!) <= 0) {
                    problems += "versionName $name isn't higher than the last release, $latest."
                }
                val lastCode =
                    Regex("""versionCode\s*=\s*(\d+)""")
                        .find(git("show", "$latest:app/build.gradle.kts"))
                        ?.groupValues
                        ?.get(1)
                        ?.toInt()
                if (lastCode != null && code <= lastCode) {
                    problems += "versionCode $code isn't higher than $latest's ($lastCode)."
                }
            }
        }
        problems
    }

val checkRelease by tasks.registering {
    description = "Checks that this build can be released as an update (versions, tag, signing key)."
    val problems = releaseProblems
    doLast {
        if (problems.isNotEmpty()) {
            throw GradleException("Not releasable:\n" + problems.joinToString("\n") { "  - $it" })
        }
    }
}

tasks.configureEach {
    if (name == "packageRelease" || name == "signReleaseBundle") dependsOn(checkRelease)
}

// Room writes the schema of every database version here; checked in, so future
// migrations can be written and tested against the real old schema.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    // Coil core only: deliberately no coil-network-* module, the app never fetches over the network.
    implementation(libs.coil.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    // TagLib (native) for writing tags: MP3, FLAC, M4A, OGG Vorbis and Opus, through a file descriptor.
    implementation(libs.taglib)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
