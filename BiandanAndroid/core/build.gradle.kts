plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
kotlin { jvmToolchain(21) }
// tools/quickadd-cases.json is the hand-ported QuickAdd case list and is also loaded by the tests.
sourceSets.test { resources.srcDir("$rootDir/tools") }
dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
