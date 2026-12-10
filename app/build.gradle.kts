import java.lang.module.ModuleFinder
import java.lang.module.Configuration as ModuleGraph

plugins {
    application
}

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

dependencies {
    implementation(project(":engine"))
    implementation(project(":assistant"))
    listOf("base", "graphics", "controls").forEach {
        implementation("org.openjfx:javafx-$it:${libs.versions.javafx.get()}:$javaFxPlatform")
    }

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

base {
    archivesName = "lapidary"
}

tasks.compileJava {
    // Records the version in module-info, where the game reads it to compare with new releases.
    options.javaModuleVersion = provider { project.version.toString() }
}

application {
    // module-info.java makes this a modular application: Gradle runs it, and writes start scripts,
    // with everything on the module path, the configuration JavaFX supports.
    applicationName = "lapidary"
    mainModule = "dev.lapidary"
    mainClass = "dev.lapidary.Launcher"
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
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
 * The modules the packaged game needs, found by resolving its module graph: the game's own and its
 * libraries' jars, and the JDK modules they require. Some libraries of the Anthropic SDK are
 * automatic modules, which jlink cannot link, so the runtime holds only the JDK and the rest ship
 * beside it on the module path.
 */
fun gameModules(jars: Collection<File>): Pair<List<File>, Set<String>> {
    val finder = ModuleFinder.of(*jars.map { it.toPath() }.toTypedArray())
    val graph = ModuleGraph.empty().resolve(ModuleFinder.compose(finder, ModuleFinder.ofSystem()), ModuleFinder.of(),
        setOf("dev.lapidary"))
    val libraries = mutableListOf<File>()
    val jdk = sortedSetOf<String>()
    for (module in graph.modules()) {
        val location = module.reference().location().orElseThrow()
        if (location.scheme == "jrt") jdk += module.name() else libraries += File(location)
    }
    return libraries to jdk
}

/** JDK modules libraries use without requiring them: SQL date types, and sun.misc.Unsafe. */
val optionalJdkModules = listOf("java.sql", "jdk.unsupported")

val jpackageWork = layout.buildDirectory.dir("jpackage-work")

tasks.register<Exec>("jpackageRuntime") {
    group = "distribution"
    description = "Links the Java runtime the packaged game runs on and gathers its modules."
    dependsOn(tasks.jar)
    val jar = tasks.jar.flatMap { it.archiveFile }
    val runtime = configurations.runtimeClasspath
    val work = jpackageWork
    inputs.files(jar, runtime)
    outputs.dir(work)
    doFirst {
        val dir = work.get().asFile
        dir.deleteRecursively()
        val (libraries, jdk) = gameModules(listOf(jar.get().asFile) + runtime.get().files)
        val mods = File(dir, "mods").apply { mkdirs() }
        libraries.forEach { it.copyTo(File(mods, it.name)) }
        val home = javaLauncher27.get().metadata.installationPath
        executable = home.file(if (isWindows) "bin/jlink.exe" else "bin/jlink").asFile.absolutePath
        args(
            "--add-modules", (jdk + optionalJdkModules).sorted().joinToString(","),
            "--strip-native-commands", "--strip-debug", "--no-header-files", "--no-man-pages",
            "--output", File(dir, "runtime").absolutePath,
        )
    }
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
    dependsOn("jpackageRuntime")
    val type = (findProperty("installerType") as String?) ?: "app-image"
    val output = layout.buildDirectory.dir("jpackage")
    val work = jpackageWork
    val packaging = layout.projectDirectory.dir("src/packaging")
    val appVersion = project.version.toString()
    inputs.dir(work)
    // The kind of package and its version change the output too: without these, asking for an
    // installer right after the application folder would count as up to date and do nothing.
    inputs.property("installerType", type)
    inputs.property("appVersion", appVersion)
    outputs.dir(output)
    doFirst {
        output.get().asFile.deleteRecursively()
        val home = javaLauncher27.get().metadata.installationPath
        executable = home.file(if (isWindows) "bin/jpackage.exe" else "bin/jpackage").asFile.absolutePath
        val icon = packaging.file(if (isWindows) "lapidary.ico" else if (isMac) "lapidary.icns" else "lapidary.png")
        args(
            "--type", type,
            "--name", "Lapidary",
            "--app-version", appVersion,
            "--vendor", "Lapidary",
            "--description", "A gem-trading card game with computer opponents and network play",
            "--dest", output.get().asFile.absolutePath,
            "--runtime-image", work.get().dir("runtime").asFile.absolutePath,
            "--module-path", work.get().dir("mods").asFile.absolutePath,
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
