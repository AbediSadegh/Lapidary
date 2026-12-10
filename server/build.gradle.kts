import org.springframework.boot.gradle.plugin.SpringBootPlugin

// The online server: a Spring Boot application that hosts games for players anywhere.
// Run it with `./gradlew :server:bootRun`, or build `server/build/libs/lapidary-server.jar`
// with `./gradlew :server:bootJar` and start that with `java -jar`.
plugins {
    java
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation(project(":engine"))
    implementation(project(":assistant"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.boot.starter.actuator)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

springBoot {
    mainClass = "dev.lapidary.server.LapidaryServer"
    buildInfo() // the version reported by /api/info and /actuator/info
}

tasks.bootJar {
    archiveFileName = "lapidary-server.jar"
}

tasks.jar {
    enabled = false // only the runnable jar is useful
}

tasks.test {
    // Mockito adds its agent to the boot class path, which turns off class data sharing; say so up front.
    jvmArgs("-Xshare:off")
}
