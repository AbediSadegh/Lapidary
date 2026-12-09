plugins {
    application
}

group = "dev.lapidary"
version = "1.1.0"

val javaFxVersion = "27"
val javaFxModules = listOf("base", "graphics", "controls")

/**
 * Maven classifier of the JavaFX native artifacts: the machine running the build, unless another
 * platform is named, as in `./gradlew distZip -PjavafxPlatform=win` to build a Windows copy on Linux.
 * One of win, mac, mac-aarch64, linux, linux-aarch64.
 */
val javaFxPlatform: String = (findProperty("javafxPlatform") as String?) ?: run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val arm = arch == "aarch64" || arch == "arm64"
    when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(27)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    javaFxModules.forEach { implementation("org.openjfx:javafx-$it:$javaFxVersion:$javaFxPlatform") }

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    // module-info.java makes this a modular application: Gradle runs it, and writes start scripts,
    // with everything on the module path, the configuration JavaFX supports.
    mainModule = "dev.lapidary"
    mainClass = "dev.lapidary.Launcher"
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

val javaLauncher27 = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(27) }
val hostOs: String = System.getProperty("os.name").lowercase()
val isWindows = hostOs.contains("win")
val isMac = hostOs.contains("mac")

tasks.register<JavaExec>("icons") {
    group = "build"
    description = "Draws the application icon into src/packaging (PNG, ICO and ICNS) for the installers."
    mainModule = "dev.lapidary"
    mainClass = "dev.lapidary.ui.IconExport"
    classpath = sourceSets.main.get().runtimeClasspath
    javaLauncher = javaLauncher27
    jvmArgs("--enable-native-access=javafx.graphics")
    args(layout.projectDirectory.dir("src/packaging").asFile.absolutePath)
}

/*
 * A native application for the operating system running the build, with its own Java runtime, so
 * players need nothing installed. jpackage can only package for the system it runs on: run this
 * task on Windows, macOS and Linux to get all three.
 *   ./gradlew jpackage                        a folder with the application (no extra tools needed)
 *   ./gradlew jpackage -PinstallerType=msi    or exe (needs WiX), dmg or pkg (macOS), deb or rpm (Linux)
 */
tasks.register<Exec>("jpackage") {
    group = "distribution"
    description = "Builds a native application with its own Java runtime for this operating system."
    dependsOn(tasks.jar)
    val type = (findProperty("installerType") as String?) ?: "app-image"
    val output = layout.buildDirectory.dir("jpackage")
    val jar = tasks.jar.flatMap { it.archiveFile }
    val runtime = configurations.runtimeClasspath
    val packaging = layout.projectDirectory.dir("src/packaging")
    val appVersion = project.version.toString()
    inputs.files(jar, runtime)
    outputs.dir(output)
    doFirst {
        output.get().asFile.deleteRecursively()
        val home = javaLauncher27.get().metadata.installationPath
        executable = home.file(if (isWindows) "bin/jpackage.exe" else "bin/jpackage").asFile.absolutePath
        val icon = packaging.file(if (isWindows) "lapidary.ico" else if (isMac) "lapidary.icns" else "lapidary.png")
        val modulePath = (listOf(jar.get().asFile) + runtime.get().files).joinToString(File.pathSeparator)
        args(
            "--type", type,
            "--name", "Lapidary",
            "--app-version", appVersion,
            "--vendor", "Lapidary",
            "--description", "A gem-trading card game with computer opponents and network play",
            "--dest", output.get().asFile.absolutePath,
            "--module-path", modulePath,
            "--module", "dev.lapidary/dev.lapidary.Launcher",
            "--java-options", "--enable-native-access=javafx.graphics",
            "--icon", icon.asFile.absolutePath,
        )
        if (type != "app-image") {
            when {
                isWindows -> args("--win-menu", "--win-shortcut", "--win-dir-chooser",
                    "--win-upgrade-uuid", "6f1d1f0e-3c0b-4d47-9b7e-6a1c2b5d9e41")
                isMac -> args("--mac-package-name", "Lapidary")
                else -> args("--linux-shortcut", "--linux-menu-group", "Game", "--linux-app-category", "games")
            }
        }
    }
}
