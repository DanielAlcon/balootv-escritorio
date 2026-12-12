// El cerebro de BalooTV: lo que es lógica pura (motor de fuentes, addons, TorBox), sin Android, para que el programa de
// Windows lo pueda usar tal cual. Traído de la tele (commit 67ccf83, GPL-3.0).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(libs.coroutines.core)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.gson)
}

// Las pruebas usan la misma lista de orígenes que la compilación (origenes.local.txt).
tasks.test {
    systemProperty("balootv.origenes", rootProject.file("origenes.local.txt").absolutePath)
}
