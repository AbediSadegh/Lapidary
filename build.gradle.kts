import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.w3c.dom.Element
import java.math.BigDecimal
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.spring.boot) apply false
}

allprojects {
    group = "dev.lapidary"
    version = "1.2.0"
}

/** The least share of lines and of branches, in percent, that a module's tests must run. */
class CoverageFloor(val lines: Int, val branches: Int)

/**
 * Checked by `check`, so a change that leaves new code untested fails the build. The floors sit a
 * little below today's coverage: raise them as tests are added, and never lower one to let a change
 * through. The desktop game's screens are tried by hand, not by tests, which keeps app's low.
 */
val coverageFloors = mapOf(
    "engine" to CoverageFloor(lines = 87, branches = 79),
    "assistant" to CoverageFloor(lines = 86, branches = 72),
    "app" to CoverageFloor(lines = 10, branches = 12),
    "server" to CoverageFloor(lines = 87, branches = 73),
)
val jacocoVersion = libs.versions.jacoco.get()

fun ratio(percent: Int): BigDecimal = BigDecimal.valueOf(percent.toLong(), 2)

// Settings every module shares: Java 27, warnings as errors, JUnit, coverage.
subprojects {
    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion = JavaLanguageVersion.of(27)
        }
        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
        }
        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            testLogging {
                events("failed")
                exceptionFormat = TestExceptionFormat.FULL
            }
        }

        // Every test run records the code it ran; check fails if coverage falls below the floor.
        apply(plugin = "jacoco")
        extensions.configure<JacocoPluginExtension> {
            toolVersion = jacocoVersion
        }
        val floor = coverageFloors[name] ?: error("Add a coverage floor for module $name to build.gradle.kts")
        tasks.named<JacocoReport>("jacocoTestReport") {
            reports {
                xml.required = true
                html.required = true
            }
        }
        tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
            violationRules {
                rule {
                    limit {
                        counter = "LINE"
                        minimum = ratio(floor.lines)
                    }
                    limit {
                        counter = "BRANCH"
                        minimum = ratio(floor.branches)
                    }
                }
            }
        }
        tasks.named("test") {
            finalizedBy("jacocoTestReport")
        }
        tasks.named("check") {
            dependsOn("jacocoTestCoverageVerification")
        }
    }
}

/*
 * Each module's coverage as a table: printed, and added to the job summary when run on GitHub
 * Actions. The full reports are in each module's build/reports/jacoco/test/html.
 */
tasks.register("coverageSummary") {
    group = "verification"
    description = "Prints each module's test coverage against its floor."
    val modules = coverageFloors.keys.toList()
    dependsOn(modules.map { ":$it:jacocoTestReport" })
    val reports = modules.associateWith {
        project(":$it").layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml")
    }
    val floors = coverageFloors
    doLast {
        val factory = DocumentBuilderFactory.newInstance().apply {
            // The report names a DTD that is not needed to read it; never fetch it.
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        fun percent(covered: Long, missed: Long) =
            if (covered + missed == 0L) "–" else "%.1f%%".format(Locale.ROOT, 100.0 * covered / (covered + missed))
        val rows = reports.map { (module, file) ->
            val totals = mutableMapOf<String, Pair<Long, Long>>()
            val report = factory.newDocumentBuilder().parse(file.get().asFile).documentElement
            val children = report.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node is Element && node.tagName == "counter") {
                    totals[node.getAttribute("type")] =
                        node.getAttribute("covered").toLong() to node.getAttribute("missed").toLong()
                }
            }
            val (lineCovered, lineMissed) = totals["LINE"] ?: (0L to 0L)
            val (branchCovered, branchMissed) = totals["BRANCH"] ?: (0L to 0L)
            val floor = floors.getValue(module)
            "| $module | ${percent(lineCovered, lineMissed)} | ${percent(branchCovered, branchMissed)} " +
                "| ${floor.lines}% / ${floor.branches}% |"
        }
        val table = (listOf(
            "| Module | Lines | Branches | Floor (lines / branches) |",
            "|---|---|---|---|",
        ) + rows).joinToString("\n")
        logger.quiet(table)
        System.getenv("GITHUB_STEP_SUMMARY")?.let { summary ->
            File(summary).appendText("### Test coverage\n\n$table\n")
        }
    }
}
