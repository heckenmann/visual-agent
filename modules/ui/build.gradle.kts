
import de.heckenmann.visualagent.gradle.GenerateBranding

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.ktlint)
    jacoco
}

group = "de.heckenmann.visualagent"
version =
    libs.versions.visual.agent
        .get()

repositories {
    google()
    mavenCentral()
}

dependencies {
    implementation(project(":protocol"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.components.resources)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.cmp.clipboard)
    implementation(libs.reorderable)
    implementation(libs.infinite.canvas)
    implementation(libs.filekit.dialogs.compose)
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    implementation(libs.commonmark)
    implementation(libs.commonmark.autolink)
    implementation(libs.commonmark.gfm.tables)
    implementation(libs.commonmark.gfm.strikethrough)
    implementation(libs.markdown.renderer)
    implementation(libs.markdown.renderer.m3)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.vintage.engine)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4.desktop)
}

compose.resources {
    // The SVG is a JVM classpath resource; only the decoder is used here.
    generateResClass = never
}

tasks.test {
    useJUnitPlatform()
    // The full offscreen Compose suite and its JVM instrumentation exceed Gradle's default test heap.
    maxHeapSize = "1536m"
    filter {
        isFailOnNoMatchingTests = false
    }
}

kotlin {
    jvmToolchain(
        libs.versions.java.toolchain
            .get()
            .toInt(),
    )
    compilerOptions {
        jvmTarget.set(
            org.jetbrains.kotlin.gradle.dsl.JvmTarget
                .fromTarget(
                    libs.versions.java.bytecode
                        .get(),
                ),
        )
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Werror", "-Xjdk-release=${libs.versions.java.bytecode.get()}")
    }
}

ktlint {
    version.set(
        libs
            .versions
            .ktlint
            .core
            .get(),
    )
    android.set(false)
}

val generatedBranding = rootProject.tasks.named<GenerateBranding>("generateBranding")
sourceSets.named("main") {
    resources.srcDir(generatedBranding.flatMap { task -> task.outputDirectory }.map { dir -> dir.dir("ui") })
}
