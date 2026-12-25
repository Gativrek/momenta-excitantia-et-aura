import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.concurrent.TimeUnit

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.ktlint)
}

// Momenta on the PC: plays the phone's music and logs what was heard for the phone.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
    // The phone's theme, compiled here as it is.
    sourceSets.main { kotlin.srcDir("$rootDir/shared-ui") }
}

// FFmpeg's own programs (the LGPL build), run as a separate process to decode music.
val ffmpeg: Configuration by configurations.creating

val unpackFfmpeg by tasks.registering(Sync::class) {
    from({ zipTree(ffmpeg.singleFile) }) {
        include("org/bytedeco/ffmpeg/windows-x86_64/*.exe", "org/bytedeco/ffmpeg/windows-x86_64/*.dll")
        exclude("**/jni*.dll", "**/ffprobe.exe")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("app-resources/windows/ffmpeg"))
}

compose.desktop {
    application {
        mainClass = "io.github.gativrek.momenta.pc.MainKt"
        jvmArgs(
            // Drawn by the processor: the graphics card's driver alone took over 150 MB and, on some, a whole thread.
            "-Dskiko.renderApi=SOFTWARE_FAST",
            "-Dsun.java2d.d3d=false",
            // A small app: little memory, given back when it's not needed, and few threads.
            "-Xms16m",
            "-Xmx256m",
            "-XX:+UseSerialGC",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=20",
            "-XX:TieredStopAtLevel=1",
        )
        // Packaging needs a full JDK (jpackage); Android Studio's has none: -PpackagingJdk=<folder>.
        providers.gradleProperty("packagingJdk").orNull?.let { javaHome = it }
        nativeDistributions {
            packageName = "Momenta"
            packageVersion = "0.1.2"
            description = "Momenta"
            vendor = "Gativrek"
            modules("java.instrument", "jdk.unsupported")
            windows { iconFile.set(project.file("packaging/momenta.ico")) }
            // FFmpeg lands beside the app, in its resources folder.
            appResourcesRootDir.set(layout.buildDirectory.dir("app-resources"))
        }
    }
}

// The installer is made with NSIS (packaging/momenta.nsi). The packaging task wants a WiX folder
// even so, though it only reads it for .msi and .exe: any folder will do.
tasks.withType<AbstractJPackageTask>().configureEach {
    wixToolsetDir.set(layout.projectDirectory.dir("packaging"))
}

/**
 * Java's own cache of loaded classes, added to the packaged app: it opens in half the time.
 * The app is started twice, off to the side in a folder of its own: once for Java's classes,
 * once for the app's. Run this instead of createDistributable before making the installer.
 */
val startupCache by tasks.registering {
    dependsOn("createDistributable")
    val app = layout.buildDirectory.dir("compose/binaries/main/app/Momenta")
    val example = layout.projectDirectory.dir("packaging/first-start")
    val home = layout.buildDirectory.dir("first-start")
    doLast {
        val folder = app.get().asFile
        val cache = File(folder, "app/momenta.jsa")
        val config = File(folder, "app/Momenta.cfg")
        val scratch = home.get().asFile
        scratch.deleteRecursively()
        example.asFile.copyRecursively(scratch)
        File(scratch, "Momenta").mkdirs()
        File(scratch, "Momenta/settings.properties")
            .writeText("music=${scratch.invariantSeparatorsPath}/music\nsync=${scratch.invariantSeparatorsPath}/sync\n")

        fun start(options: String) {
            val process =
                ProcessBuilder(File(folder, "Momenta.exe").path)
                    .redirectErrorStream(true)
                    .redirectOutput(File(scratch, "output.txt"))
                    .apply {
                        environment()["LOCALAPPDATA"] = scratch.path
                        environment()["JAVA_TOOL_OPTIONS"] = options
                    }.start()
            if (!process.waitFor(90, TimeUnit.SECONDS)) {
                process.descendants().forEach { it.destroyForcibly() }
                process.destroyForcibly()
                throw GradleException("Momenta didn't close by itself: see ${scratch.path}/output.txt")
            }
        }
        start("-Xshare:dump")
        start("-XX:ArchiveClassesAtExit=${cache.path} -Dmomenta.closeAfterMs=6000")
        if (!cache.isFile) throw GradleException("No startup cache was made: see ${scratch.path}/output.txt")
        config.appendText("java-options=-XX:SharedArchiveFile=\$APPDIR\\momenta.jsa\n")
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(unpackFfmpeg) }

// The phone's icons: Compose reads Android's vector files as they are.
tasks.processResources {
    from("$rootDir/app/src/main/res/drawable") {
        include("ic_*.xml")
        exclude("ic_launcher*", "ic_notification*")
        into("icons")
    }
}

tasks.test {
    // Draws packaging/momenta.ico again after a change to the logo: -PmakeIcon.
    if (providers.gradleProperty("makeIcon").isPresent) {
        systemProperty("momenta.icon", file("packaging/momenta.ico").path)
    }
    // Tries the real decoder and sound card too (muted): -Pmusic=<folder with music>.
    val music = providers.gradleProperty("music").orNull
    if (music != null) {
        dependsOn(unpackFfmpeg)
        systemProperty("momenta.music", music)
        systemProperty(
            "momenta.ffmpeg",
            layout.buildDirectory
                .dir("app-resources/windows/ffmpeg")
                .get()
                .asFile.path,
        )
        testLogging.showStandardStreams = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    ffmpeg(variantOf(libs.ffmpeg) { classifier("windows-x86_64") }) { isTransitive = false }
    testImplementation(libs.junit)
}
