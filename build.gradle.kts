import com.github.jk1.license.render.CsvReportRenderer
import com.github.jk1.license.render.ExtendedJsonReportRenderer
import com.github.jk1.license.render.InventoryHtmlReportRenderer
import com.github.jk1.license.render.ReportRenderer
import de.heckenmann.danny.gradle.GenerateBranding
import de.heckenmann.danny.gradle.VerifyKotlinFileHeaders
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

plugins {
    base
    java
    jacoco
    id("danny.test-conventions") apply false
    alias(libs.plugins.license.report)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.spring) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Check the selected Kotlin source sets once from the root check lifecycle.
detekt {
    toolVersion = libs.versions.detekt.get()
    source.setFrom(
        subprojects.map { module ->
            module.fileTree("src") {
                include("main/kotlin/**/*.kt", "test/kotlin/**/*.kt")
                exclude("**/generated/**")
            }
        },
    )
    config.setFrom(layout.projectDirectory.file("config/detekt/complexity.yml"))
    basePath.set(layout.projectDirectory.asFile)
    baseline = layout.projectDirectory.file("config/detekt/complexity-baseline.xml").asFile
}

dependencies {
    detektPlugins(project(":quality-rules"))
}

tasks.named<Detekt>("detekt") {
    reports {
        checkstyle.required.set(true)
        checkstyle.outputLocation.set(layout.buildDirectory.file("reports/detekt/complexity.xml"))
    }
}

val rootDetektTask = tasks.named<Detekt>("detekt")
project(":quality-rules") {
    tasks.withType<Test>().configureEach {
        val selectedSources = rootDetektTask.get().source.files
        val testSources = project.layout.projectDirectory.dir("src/test/kotlin").asFile
        systemProperty(
            "quality.rules.detekt.test.sources",
            selectedSources.filter { it.startsWith(testSources) }.map { it.relativeTo(testSources).invariantSeparatorsPath }.sorted().joinToString("\n"),
        )
    }
}

// Use one JDK for build/test/runtime while keeping Java and Kotlin API/bytecode targets aligned.
val javaBytecodeVersion =
    libs.versions.java.bytecode
        .get()
        .toInt()
java {
    toolchain {
        languageVersion.set(
            JavaLanguageVersion.of(
                libs.versions.java.toolchain
                    .get()
                    .toInt(),
            ),
        )
    }
}
allprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(javaBytecodeVersion)
    }
}

val verifyJavaToolchains =
    tasks.register("verifyJavaToolchains") {
        group = "verification"
        description = "Verifies one configured JDK for compilation/tests and the shared Java bytecode release."
        doLast {
            val expectedJdk =
                libs.versions.java.toolchain
                    .get()
                    .toInt()
            allprojects.forEach { target ->
                target.extensions.findByType<JavaPluginExtension>()?.let { java ->
                    check(
                        java.toolchain.languageVersion
                            .get()
                            .asInt() == expectedJdk,
                    ) {
                        "${target.path} must use the shared JDK $expectedJdk toolchain"
                    }
                }
                target.tasks.withType<JavaCompile>().forEach { compile ->
                    check(compile.options.release.get() == javaBytecodeVersion) { "${compile.path} has a different bytecode release" }
                    check(
                        compile.javaCompiler
                            .get()
                            .metadata.languageVersion
                            .asInt() == expectedJdk,
                    ) {
                        "${compile.path} must compile with JDK $expectedJdk"
                    }
                }
                target.tasks.withType<Test>().forEach { test ->
                    check(
                        test.javaLauncher
                            .get()
                            .metadata.languageVersion
                            .asInt() == expectedJdk,
                    ) {
                        "${test.path} must run with JDK $expectedJdk"
                    }
                }
            }
        }
    }

licenseReport {
    projects = (listOf(project) + subprojects).toTypedArray()
    buildScriptProjects = (listOf(project) + subprojects).toTypedArray()
    configurations = arrayOf("compileClasspath", "runtimeClasspath", "testRuntimeClasspath")
    renderers =
        arrayOf<ReportRenderer>(
            CsvReportRenderer(),
            InventoryHtmlReportRenderer(),
            ExtendedJsonReportRenderer("licenses-all.json", false),
        )
}

val pluginClasspathReports =
    allprojects.map { target ->
        target.tasks.register("exportBuildPluginClasspath") {
            val report = target.layout.buildDirectory.file("reports/dependency-license/build-plugins.txt")
            doLast {
                val coordinates =
                    target.buildscript.configurations
                        .getByName("classpath")
                        .incoming.resolutionResult.allComponents
                        .mapNotNull { component ->
                            (component.id as? ModuleComponentIdentifier)?.let { id ->
                                "${id.group}:${id.module}:${id.version}"
                            }
                        }.distinct()
                        .sorted()
                report.get().asFile.apply {
                    parentFile.mkdirs()
                    writeText(coordinates.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

tasks.register("generateBuildPluginInventory") {
    group = "reporting"
    description = "Lists the resolved build-plugin classpath of every project."
    dependsOn(pluginClasspathReports)
    val report = layout.buildDirectory.file("reports/dependency-license/build-plugins.csv")
    doLast {
        val projectsByCoordinate =
            allprojects
                .flatMap { target ->
                    target.layout.buildDirectory
                        .file("reports/dependency-license/build-plugins.txt")
                        .get()
                        .asFile
                        .readLines()
                        .filter(String::isNotBlank)
                        .map { coordinate -> coordinate to target.path }
                }.groupBy({ it.first }, { it.second })
        val rows =
            projectsByCoordinate.toSortedMap().map { (coordinate, projects) ->
                "$coordinate,\"${projects.distinct().sorted().joinToString(" ")}\""
            }
        report.get().asFile.apply {
            parentFile.mkdirs()
            writeText((listOf("coordinate,projects") + rows).joinToString("\n", postfix = "\n"))
        }
    }
}

val dependencyScopeReports =
    allprojects.map { target ->
        target.tasks.register("exportDependencyScopes") {
            val report = target.layout.buildDirectory.file("reports/dependency-license/dependency-scopes.txt")
            doLast {
                val rows =
                    listOf("compileClasspath", "runtimeClasspath", "testRuntimeClasspath")
                        .flatMap { configurationName ->
                            val configuration = target.configurations.findByName(configurationName)
                            configuration
                                ?.incoming
                                ?.resolutionResult
                                ?.allComponents
                                .orEmpty()
                                .mapNotNull { component ->
                                    (component.id as? ModuleComponentIdentifier)?.let { id ->
                                        "${id.group}:${id.module}:${id.version},${target.path},$configurationName"
                                    }
                                }
                        }.distinct()
                        .sorted()
                report.get().asFile.apply {
                    parentFile.mkdirs()
                    writeText(rows.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

tasks.register("generateDependencyScopeInventory") {
    group = "reporting"
    description = "Lists resolved dependencies by project and classpath scope."
    dependsOn(dependencyScopeReports)
    val report = layout.buildDirectory.file("reports/dependency-license/dependency-scopes.csv")
    doLast {
        val rows =
            allprojects
                .flatMap { target ->
                    target.layout.buildDirectory
                        .file("reports/dependency-license/dependency-scopes.txt")
                        .get()
                        .asFile
                        .readLines()
                        .filter(String::isNotBlank)
                }.distinct()
                .sorted()
        report.get().asFile.apply {
            parentFile.mkdirs()
            writeText((listOf("coordinate,project,configuration") + rows).joinToString("\n", postfix = "\n"))
        }
    }
}

group = "de.heckenmann.danny"
version =
    libs.versions.danny
        .get()

tasks.register("printProjectVersion") {
    group = "help"
    description = "Prints the Danny version used by Gradle and release packages."
    doLast {
        println(project.version)
    }
}

repositories {
    mavenCentral()
}

val generateBranding =
    tasks.register<GenerateBranding>("generateBranding") {
        group = "build"
        description = "Renders PNG, ICO and ICNS icons from the Danny SVG artwork."
        sourceSvg.set(layout.projectDirectory.file("branding/danny.svg"))
        smallIconSvg.set(layout.projectDirectory.file("branding/danny-small.svg"))
        outputDirectory.set(layout.buildDirectory.dir("generated/danny-branding"))
    }

val verifyGeneratedBranding =
    tasks.register("verifyGeneratedBranding") {
        group = "verification"
        description = "Verifies that the generated icons have valid headers, dimensions and consistent content."
        dependsOn(generateBranding)
        val generated = generateBranding.flatMap { it.outputDirectory }
        inputs.dir(generated)
        doLast {
            val directory = generated.get().asFile
            val uiPng = directory.resolve("ui/icons/danny.png").readBytes()
            val composePng = directory.resolve("compose/drawable/danny.png").readBytes()
            check(uiPng.contentEquals(composePng)) { "Generated UI and Compose PNG icons differ." }
            val pngHeader = ByteBuffer.wrap(uiPng)
            check(
                uiPng.size >= 24 &&
                    uiPng.copyOfRange(0, 8).contentEquals(
                        byteArrayOf(
                            137.toByte(),
                            80,
                            78,
                            71,
                            13,
                            10,
                            26,
                            10,
                        ),
                    ),
            ) { "Generated application icon has an invalid PNG signature." }
            check(pngHeader.getInt(16) == 1024 && pngHeader.getInt(20) == 1024) {
                "Application PNG is not 1024 x 1024."
            }
            val ico = directory.resolve("packaging/danny.ico").readBytes()
            check(ico.size > 118) { "Windows ICO is incomplete." }
            val icoHeader = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN)
            check(icoHeader.short.toInt() == 0 && icoHeader.short.toInt() == 1 && icoHeader.short.toInt() == 7) {
                "Windows ICO has an invalid icon directory."
            }
            val icns = directory.resolve("packaging/danny.icns").readBytes()
            check(icns.size > 8 && icns.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "icns") {
                "macOS ICNS header is missing."
            }
            check(ByteBuffer.wrap(icns).getInt(4) == icns.size) { "macOS ICNS length is invalid." }
        }
    }

// Keep each import policy limited to the source trees that it already governs.
fun registerImportPolicy(
    taskSuffix: String,
    policyFile: String,
    modulePaths: List<String>,
    sourceSets: List<String> = listOf("main"),
    excludeFile: String? = null,
) = tasks.register<Detekt>("detekt${taskSuffix}Imports") {
    description = "Checks the $policyFile architectural import boundary."
    setSource(
        modulePaths.flatMap { modulePath ->
            sourceSets.map { sourceSet ->
                project(modulePath).fileTree("src/$sourceSet") {
                    include("**/*.kt")
                    excludeFile?.let { exclude("**/$it") }
                }
            }
        },
    )
    config.setFrom(layout.projectDirectory.file("config/detekt/$policyFile.yml"))
    basePath.set(layout.projectDirectory.asFile.absolutePath)
    reports.checkstyle.required.set(true)
}

val architectureImportChecks =
    listOf(
        registerImportPolicy(
            "DesktopApi",
            "desktop-api-imports",
            listOf(":application", ":ui", ":providers", ":provider-openai-codex", ":tools"),
            listOf("main", "test"),
        ),
        registerImportPolicy("UiBackend", "ui-backend-imports", listOf(":ui")),
        registerImportPolicy("ReactorBoundary", "reactor-imports", listOf(":ui", ":protocol")),
        registerImportPolicy(
            "DesktopSpring",
            "desktop-spring-imports",
            listOf(":desktop"),
            excludeFile = "DesktopRuntimeBootstrap.kt",
        ),
    )

val architectureCheck =
    tasks.register("architectureCheck") {
        group = "verification"
        description = "Checks module dependencies and UI-facing implementation boundaries."
        dependsOn("verifyModuleDependencies", "verifyReactorBoundaries", ":application:desktopApiUsageCheck")
        dependsOn(architectureImportChecks)
    }

val verifyKotlinFileHeaders =
    tasks.register<VerifyKotlinFileHeaders>("verifyKotlinFileHeaders") {
        group = "verification"
        description = "Checks SPDX headers in all handwritten Kotlin sources."
        repositoryRoot.set(layout.projectDirectory)
    }

val sourceQualityCheck =
    tasks.register("sourceQualityCheck") {
        group = "verification"
        description = "Checks Kotlin formatting and repository source policies."
        dependsOn(verifyKotlinFileHeaders)
        dependsOn(
            "ktlintCheck",
            ":detekt",
            ":application:locAndPackageSizeCheck",
        )
    }

val buildConsistencyCheck =
    tasks.register("buildConsistencyCheck") {
        group = "verification"
        description = "Checks generated branding, centralized versions, and compiler/toolchain compatibility."
        dependsOn(verifyJavaToolchains)
        dependsOn(
            verifyGeneratedBranding,
            "verifyCentralizedVersions",
            "verifyKtlintCompilerCompatibility",
        )
    }

val documentationCheck =
    tasks.register("documentationCheck") {
        group = "verification"
        description = "Checks required use-case documentation."
        dependsOn(":application:useCaseDocumentationCheck")
    }

tasks.named("check") {
    dependsOn(architectureCheck, sourceQualityCheck, buildConsistencyCheck, documentationCheck)
    dependsOn(
        ":application:check",
        ":ui:check",
        ":protocol:check",
        ":desktop:check",
        ":agent-core:check",
        ":model-core:check",
        ":provider-core:check",
        ":provider-standard:check",
        ":providers:check",
        ":provider-openai-codex:check",
        ":provider-codex-direct:check",
        ":tool-standard:check",
        ":tool-javascript:check",
        ":tools:check",
        ":task-core:check",
        ":release-tools:check",
        ":quality-rules:check",
    )
}

val verificationModules =
    listOf(
        ":application",
        ":ui",
        ":protocol",
        ":desktop",
        ":agent-core",
        ":model-core",
        ":provider-core",
        ":provider-standard",
        ":provider-openai-codex",
        ":provider-codex-direct",
        ":providers",
        ":tool-standard",
        ":tool-javascript",
        ":tools",
        ":task-core",
        ":release-tools",
        ":quality-rules",
    )
val clientModules = listOf(":ui", ":protocol")

val unusedCodeDetektConfig = layout.projectDirectory.file("config/detekt/unused-code.yml")

subprojects {
    pluginManager.apply("danny.test-conventions")
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        pluginManager.apply("dev.detekt")
        dependencies.add("detektPlugins", rootProject.project(":quality-rules"))
        extensions.configure<DetektExtension> {
            toolVersion = rootProject.libs.versions.detekt.get()
            config.setFrom(unusedCodeDetektConfig)
            basePath.set(rootProject.layout.projectDirectory.asFile)
        }
        // The root Detekt task already handles syntax-only checks.
        tasks.withType<Detekt>().configureEach {
            if (name == "detekt") enabled = false
            if (name == "detektMain") exclude("**/generated/**")
        }
        // The Kotlin JVM plugin gives detektMain each module's compile classpath.
        val productionDetektTask = "${project.path}:detektMain"
        sourceQualityCheck.configure { dependsOn(productionDetektTask) }
        tasks.named("check") {
            dependsOn("detektMain")
        }
    }
}

tasks.register("verifyKtlintCompilerCompatibility") {
    group = "verification"
    description = "Ensures KtLint resolves the compiler version it was built against."
    dependsOn(
        verificationModules.mapNotNull { modulePath ->
            val moduleProject = project(modulePath)
            val ktlintConfiguration = moduleProject.configurations.findByName("ktlint") ?: return@mapNotNull null
            moduleProject.tasks.register("verifyKtlintCompilerCompatibility") {
                group = "verification"
                description = "Ensures this module resolves the expected KtLint compiler version."
                doLast {
                    val compilerVersion =
                        ktlintConfiguration.incoming.resolutionResult.allComponents
                            .mapNotNull { component -> component.moduleVersion }
                            .firstOrNull { module ->
                                module.group == "org.jetbrains.kotlin" &&
                                    module.name == "kotlin-compiler-embeddable"
                            }?.version
                    val expectedVersion =
                        rootProject.libs.versions.ktlint.kotlin
                            .get()
                    check(compilerVersion == expectedVersion) {
                        "$modulePath resolved ${compilerVersion ?: "no compiler"}, expected $expectedVersion"
                    }
                }
            }
        },
    )
}

tasks.named("build") {
    dependsOn(
        ":application:build",
        ":ui:build",
        ":protocol:build",
        ":desktop:build",
        ":agent-core:build",
        ":model-core:build",
        ":release-tools:build",
        ":quality-rules:build",
        ":provider-core:build",
        ":provider-standard:build",
        ":providers:build",
        ":provider-openai-codex:build",
        ":provider-codex-direct:build",
        ":tool-standard:build",
        ":tool-javascript:build",
        ":tools:build",
        "verifyPackages",
    )
}

tasks.register("verifyPackages") {
    group = "verification"
    description = "Verifies the executable desktop JAR and native launcher."
    dependsOn(
        ":desktop:verifyExecutableJar",
        ":desktop:verifyMacOsNativeDnsResolverAbsent",
        ":desktop:verifyNativeDistributionLauncher",
    )
}

gradle.projectsEvaluated {
    val moduleProjects =
        listOf(
            ":application",
            ":ui",
            ":protocol",
            ":desktop",
            ":agent-core",
            ":model-core",
            ":provider-core",
            ":provider-standard",
            ":provider-openai-codex",
            ":provider-codex-direct",
            ":providers",
            ":tool-standard",
            ":tool-javascript",
            ":tools",
            ":task-core",
            ":release-tools",
            ":quality-rules",
        )
    val moduleMainSourceSets =
        moduleProjects.map { modulePath ->
            project(modulePath).extensions.getByType<SourceSetContainer>().getByName("main")
        }
    val moduleTestExecutionData =
        moduleProjects.map { modulePath ->
            project(modulePath).layout.buildDirectory.file("jacoco/test.exec")
        }
    tasks.named<Test>("test") {
        dependsOn(moduleProjects.map { modulePath -> "$modulePath:test" })
        // Native module test tasks execute every suite once and preserve their classpaths.
        finalizedBy(tasks.jacocoTestReport)
    }
    // Give reporting and verification exactly the same filtered class files.
    val coveredClassFiles =
        files(
            moduleMainSourceSets.map { sourceSet ->
                sourceSet.output.classesDirs.map { classesDir ->
                    fileTree(classesDir) {
                        // Protobuf generates transport implementation classes; coverage belongs
                        // to the handwritten protocol adapters, not generated builders/accessors.
                        exclude("de/heckenmann/danny/protocol/v1/**")
                        // Branding constants are compiled into standalone modules from one source file.
                        exclude("de/heckenmann/danny/branding/ProductNameKt.class")
                        // Remote transfer adapters require live HTTP/FTP/SSH endpoints; their
                        // bounded service orchestration and validation are covered by unit tests.
                        exclude("de/heckenmann/danny/workspace/WorkspaceDownloadTransport*")
                        exclude("de/heckenmann/danny/workspace/WorkspaceScpTransport*")
                    }
                }
            },
        )
    tasks.jacocoTestReport {
        dependsOn(tasks.test)
        executionData(moduleTestExecutionData)
        classDirectories.setFrom(coveredClassFiles)
        reports {
            xml.required.set(true)
            html.required.set(true)
        }
    }
    tasks.jacocoTestCoverageVerification {
        dependsOn(tasks.test)
        executionData(moduleTestExecutionData)
        classDirectories.setFrom(coveredClassFiles)
        violationRules {
            rule {
                limit {
                    counter = "LINE"
                    value = "COVEREDRATIO"
                    minimum = "0.80".toBigDecimal()
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn(tasks.jacocoTestCoverageVerification)
}

tasks.register("ktlintCheck") {
    group = "verification"
    description = "Checks Kotlin formatting across modules."
    dependsOn(
        ":application:ktlintCheck",
        ":ui:ktlintCheck",
        ":protocol:ktlintCheck",
        ":desktop:ktlintCheck",
        ":agent-core:ktlintCheck",
        ":model-core:ktlintCheck",
        ":provider-core:ktlintCheck",
        ":provider-standard:ktlintCheck",
        ":provider-openai-codex:ktlintCheck",
        ":provider-codex-direct:ktlintCheck",
        ":tool-standard:ktlintCheck",
        ":tool-javascript:ktlintCheck",
        ":task-core:ktlintCheck",
        ":release-tools:ktlintCheck",
        ":quality-rules:ktlintCheck",
    )
}

tasks.register("copyAllDependencies") {
    dependsOn(":application:copyAllDependencies")
}

tasks.register("verifyModuleDependencies") {
    group = "verification"
    description = "Verifies the directed dependency graph between Danny modules."
    doLast {
        val moduleDependencies =
            setOf(
                ":application",
                ":ui",
                ":protocol",
                ":desktop",
                ":agent-core",
                ":model-core",
                ":provider-core",
                ":provider-standard",
                ":provider-openai-codex",
                ":provider-codex-direct",
                ":providers",
                ":tool-standard",
                ":tool-javascript",
                ":tools",
                ":task-core",
                ":release-tools",
                ":quality-rules",
            ).associateWith { modulePath ->
                project(modulePath)
                    .configurations
                    .filter { configuration -> !configuration.name.contains("test", ignoreCase = true) }
                    .flatMap { configuration ->
                        configuration.dependencies
                            .withType(org.gradle.api.artifacts.ProjectDependency::class.java)
                            // The checker plug-in runs in Detekt, not on the Kotlin compilation or runtime classpaths.
                            .filterNot { configuration.name == "detektPlugins" && it.path == ":quality-rules" }
                            .map { it.path }
                    }.toSet()
            }
        val expectedDependencies =
            mapOf(
                ":application" to setOf(":providers", ":tools", ":protocol"),
                ":ui" to setOf(":protocol"),
                ":protocol" to setOf(":task-core", ":model-core"),
                ":model-core" to emptySet(),
                ":task-core" to emptySet(),
                ":release-tools" to emptySet(),
                ":quality-rules" to emptySet(),
                ":desktop" to setOf(":ui", ":application", ":protocol"),
                ":agent-core" to emptySet(),
                ":provider-core" to setOf(":agent-core", ":model-core"),
                ":provider-standard" to setOf(":agent-core", ":provider-core"),
                ":provider-openai-codex" to setOf(":agent-core", ":provider-core"),
                ":provider-codex-direct" to setOf(":provider-core", ":provider-standard"),
                ":providers" to setOf(":provider-standard", ":provider-openai-codex", ":provider-codex-direct"),
                ":tool-standard" to setOf(":task-core", ":model-core"),
                ":tool-javascript" to setOf(":agent-core", ":tool-standard"),
                ":tools" to setOf(":tool-standard", ":tool-javascript"),
            )
        val violations =
            expectedDependencies.flatMap { (modulePath, expected) ->
                val actual = moduleDependencies.getValue(modulePath)
                buildList {
                    if (!actual.containsAll(expected)) add("$modulePath missing ${expected - actual}")
                    if (!expected.containsAll(actual)) add("$modulePath has forbidden dependencies ${actual - expected}")
                }
            }
        val forbiddenUiImports =
            Regex("(?:org\\.springframework|de\\.heckenmann\\.danny\\.(agent|config|error|knowledge|server|todo|workspace))")
        val uiSourceViolations =
            fileTree(project(":ui").projectDir.resolve("src/main"))
                .matching { include("**/*.kt") }
                .files
                .flatMap { source ->
                    source.readLines().mapIndexedNotNull { index, line ->
                        if (forbiddenUiImports.containsMatchIn(line)) "$source:${index + 1}: $line" else null
                    }
                }
        val desktopSourceViolations =
            fileTree(project(":desktop").projectDir.resolve("src/main"))
                .matching { include("**/*.kt") }
                .files
                .flatMap { source ->
                    source.readLines().mapIndexedNotNull { index, line ->
                        val value = line.trim()
                        val directPort = Regex("\\bApplicationPort\\s+by\\b|\\.getBean[<(].*\\bApplicationPort\\b")
                        if (directPort.containsMatchIn(value)) {
                            "$source:${index + 1}: desktop presentation must use the gRPC client"
                        } else {
                            null
                        }
                    }
                }
        check(violations.isEmpty() && uiSourceViolations.isEmpty() && desktopSourceViolations.isEmpty()) {
            buildString {
                if (violations.isNotEmpty()) {
                    appendLine("Module dependency graph violation:")
                    appendLine(violations.joinToString("\n"))
                }
                if (uiSourceViolations.isNotEmpty()) {
                    appendLine("UI source must use protocol-owned types only:")
                    appendLine(uiSourceViolations.joinToString("\n"))
                }
                if (desktopSourceViolations.isNotEmpty()) {
                    appendLine("Desktop transport boundary violation:")
                    appendLine(desktopSourceViolations.joinToString("\n"))
                }
            }
        }
    }
}

tasks.register("verifyAutonomousReactorContracts") {
    group = "verification"
    description = "Keeps autonomous server execution Reactor-native."
    doLast {
        val base = file("application/src/main/kotlin/de/heckenmann/danny")
        val sources =
            fileTree(base.resolve("orchestration")).matching { include("**/*.kt") }.files +
                listOf("SubAgent.kt", "TodoToolCompletion.kt", "SubAgentJobScheduler.kt", "SubAgentExecutionControl.kt")
                    .map { base.resolve("agent/$it") }
        val forbidden = Regex("kotlinx\\.coroutines|\\bsuspend\\s+fun\\b|\\.block(?:Required)?\\s*\\(|\\brunBlocking\\b")
        val violations =
            sources.flatMap { source ->
                source.readLines().mapIndexedNotNull { index, line ->
                    if (forbidden.containsMatchIn(line)) "$source:${index + 1}: $line" else null
                }
            }
        check(violations.isEmpty()) {
            "Autonomous server execution must retain Reactor contracts:\n" + violations.joinToString("\n")
        }
    }
}

tasks.register("verifyReactorBoundaries") {
    dependsOn("verifyAutonomousReactorContracts")
    group = "verification"
    description = "Prevents Project Reactor from leaking into UI-facing modules."
    dependsOn(
        clientModules.map { modulePath ->
            val moduleProject = project(modulePath)
            moduleProject.tasks.register("verifyReactorBoundary") {
                group = "verification"
                description = "Prevents Project Reactor from leaking into this UI-facing module."
                doLast {
                    val dependencyViolations =
                        listOf("compileClasspath", "runtimeClasspath")
                            .flatMap { configurationName ->
                                moduleProject.configurations
                                    .findByName(configurationName)
                                    ?.incoming
                                    ?.resolutionResult
                                    ?.allComponents
                                    ?.mapNotNull { component -> component.moduleVersion }
                                    ?.filter { module -> module.group == "io.projectreactor" }
                                    ?.map { module ->
                                        "$modulePath:$configurationName resolves ${module.group}:${module.name}:${module.version}"
                                    }.orEmpty()
                            }.distinct()
                    check(dependencyViolations.isEmpty()) {
                        buildString {
                            appendLine("UI-facing modules must not resolve Project Reactor:")
                            appendLine(dependencyViolations.joinToString("\n"))
                        }
                    }
                }
            }
        },
    )
    doLast {
        val sourceViolations =
            clientModules.flatMap { modulePath ->
                fileTree(project(modulePath).projectDir.resolve("src/main"))
                    .matching { include("**/*.kt") }
                    .files
                    .flatMap { source ->
                        source.readLines().mapIndexedNotNull { index, line ->
                            if (Regex("\\breactor\\.").containsMatchIn(line)) "$source:${index + 1}: $line" else null
                        }
                    }
            }
        check(sourceViolations.isEmpty()) {
            buildString {
                if (sourceViolations.isNotEmpty()) {
                    appendLine("UI-facing source must not import Project Reactor:")
                    appendLine(sourceViolations.joinToString("\n"))
                }
            }
        }
    }
}

tasks.register("verifyCentralizedVersions") {
    group = "verification"
    description = "Prevents inline dependency and plugin versions in main-build module scripts."
    val moduleBuildFiles =
        listOf(
            "application/build.gradle.kts",
            "modules/ui/build.gradle.kts",
            "modules/protocol/build.gradle.kts",
            "modules/desktop/build.gradle.kts",
            "modules/agent-core/build.gradle.kts",
            "modules/model-core/build.gradle.kts",
            "modules/release-tools/build.gradle.kts",
            "modules/provider-core/build.gradle.kts",
            "modules/providers/build.gradle.kts",
            "modules/provider-openai-codex/build.gradle.kts",
            "modules/provider-codex-direct/build.gradle.kts",
            "modules/providers-bundle/build.gradle.kts",
            "modules/tools/build.gradle.kts",
            "modules/tool-javascript/build.gradle.kts",
            "modules/tools-bundle/build.gradle.kts",
        ).map(rootProject.projectDir::resolve)
    inputs.files(moduleBuildFiles)
    doLast {
        val pluginVersion = Regex("""(?:kotlin|id)\([^)]*\)\s+version\s+\"""")
        val dependencyVersion = Regex("""\"[\w.-]+:[\w.-]+:[^\"${'$'}]+\"""")
        val projectVersion = Regex("""^\s*version\s*=\s*\"""", RegexOption.MULTILINE)
        val violations =
            moduleBuildFiles.flatMap { buildFile ->
                val content = buildFile.readText()
                buildList {
                    if (pluginVersion.containsMatchIn(content)) add("$buildFile contains an inline plugin version")
                    if (dependencyVersion.containsMatchIn(content)) add("$buildFile contains an inline dependency version")
                    if (projectVersion.containsMatchIn(content)) add("$buildFile contains an inline project version")
                }
            }
        check(violations.isEmpty()) { "Centralized version check failed:\n${violations.joinToString("\n")}" }
    }
}

apply(from = "gradle/test-signatures.gradle.kts")
