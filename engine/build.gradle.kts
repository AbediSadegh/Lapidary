// The game itself, with no user interface: rules, computer players, sessions, the network
// protocol and the client for online servers. Both the desktop app and the server use it.
plugins {
    `java-library`
}

dependencies {
    implementation(libs.jackson.databind)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
