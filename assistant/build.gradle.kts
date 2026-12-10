// The game's Claude roles - a coach, an analyst and a commentator - on the official Anthropic
// Java SDK. The desktop game and the server both use it; the engine stays free of network services.
plugins {
    `java-library`
}

dependencies {
    api(project(":engine"))
    implementation(libs.anthropic.java)

    testImplementation(libs.jackson.databind) // to read the requests the SDK sends
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
