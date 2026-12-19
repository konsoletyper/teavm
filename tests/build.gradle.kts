import org.jetbrains.kotlin.gradle.dsl.jvm.JvmTargetValidationMode
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/*
 *  Copyright 2023 Alexey Andreev.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    scala
    id("mac-remote-test")
    id("local-properties")
}

description = "Tests"

javaVersion {
    version = JavaVersion.VERSION_25
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

kotlin {
    jvmToolchain(25)
}


scala {
    scalaVersion = libs.versions.scala.get()
}

dependencies {
    testImplementation(project(":core"))
    testImplementation(project(":extension:spi"))
    testImplementation(project(":classlib"))
    testImplementation(project(":jso:apis"))
    testImplementation(project(":platform"))
    testImplementation(project(":metaprogramming:impl"))
    testImplementation(project(":tools:core"))
    testImplementation(project(":tools:junit"))
    testImplementation(project(":tools:browser-runner"))
    testImplementation(libs.hppc)
    testImplementation(libs.asm)
    testImplementation(libs.rhino)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlin.serialization.json)
    testAnnotationProcessor(project(":extension:processor"))
    testImplementation(project(":bootstrap-compiler:junit"))
}

/*
 * Bootstrap Wasm GC platform compiles tests with TeaVM compiled to Wasm GC (see :bootstrap-compiler:junit-compiler).
 * Building such compiler is expensive and it depends on almost every module (core, classlib, etc),
 * so to avoid rebuilding it on every change, test tasks depend on it only when this platform is explicitly
 * enabled with `teavm.tests.bootstrap-wasm-gc=true`. Additionally, `teavm.tests.bootstrap-wasm-gc.compiler`
 * can point to pre-built compiler directory (relative to root project; output of :bootstrap-compiler:junit-compiler:assembleCompiler),
 * in which case compiler is not built at all; note that it's your responsibility to keep it in sync
 * with the rest of the code in this case.
 */
val bootstrapWasmGCEnabled = localProperties.get("teavm.tests.bootstrap-wasm-gc").orElse("false").get()
        .toBoolean()
val bootstrapWasmGCPrebuiltCompiler = localProperties.get("teavm.tests.bootstrap-wasm-gc.compiler").orNull
val bootstrapCompiler = configurations.create("bootstrapCompiler") {
    isCanBeConsumed = false
    isTransitive = false
}
if (bootstrapWasmGCEnabled && bootstrapWasmGCPrebuiltCompiler == null) {
    dependencies {
        bootstrapCompiler(project(path = ":bootstrap-compiler:junit-compiler", configuration = "bootstrapCompiler"))
    }
}

val isWindowsOs = System.getProperty("os.name").lowercase().contains("win")
val cCompilerOverridden = localProperties.get("teavm.tests.c.compiler").isPresent
val defaultCCompiler = if (isWindowsOs) "compile-c-windows-fast.bat" else "compile-c-unix-fast.sh"
val defaultCRunWrapper = if (isWindowsOs) "" else "bash run-process-unix-gdb.sh"
// only run our own env setup script when we're compiling with our own default Windows compiler
// script; a custom teavm.tests.c.compiler is expected to set up whatever environment it needs itself.
val defaultCEnvScript = if (isWindowsOs && !cCompilerOverridden) "setup-msvc-env.bat" else ""

// Blank values are treated as absent by localProperties, so `none` is used to explicitly disable
// a wrapper or a script that is enabled by default.
fun optionalCommand(name: String, defaultValue: String): String {
    val value = localProperties.get(name).orElse(defaultValue).get()
    return if (value == "none") "" else value
}

tasks.withType<Test>().configureEach {
    systemProperty("teavm.junit.target", layout.buildDirectory.dir("teavm-tests").get().asFile.absolutePath)
    val browser = localProperties.get("teavm.tests.browser").orElse("browser-chrome").get()

    systemProperty("teavm.junit.js", localProperties.get("teavm.tests.js").orElse("true").get())
    systemProperty("teavm.junit.js.runner", browser)
    systemProperty("teavm.junit.minified", localProperties.get("teavm.tests.minified").orElse("true").get())
    systemProperty("teavm.junit.optimized", localProperties.get("teavm.tests.optimized").orElse("true").get())
    systemProperty("teavm.junit.js.decodeStack", localProperties.get("teavm.tests.decodeStack")
            .orElse("false").get())

    systemProperty("teavm.junit.wasm-gc", localProperties.get("teavm.tests.wasm-gc").orElse("true").get())
    systemProperty("teavm.junit.wasm-gc.runner", browser)
    systemProperty("teavm.junit.wasm-gc.disasm", localProperties.get("teavm.tests.wasm-gc.disasm")
        .orElse("false").get())

    // Whether to run tests on JVM in addition to TeaVM backends
    systemProperty("teavm.junit.jvm", localProperties.get("teavm.tests.jvm").orElse("true").get())

    // Checks IR invariants at some points of compilation pipeline, see ProgramChecker
    systemProperty("teavm.checkIr", localProperties.get("teavm.tests.checkIr").orElse("false").get())

    systemProperty("teavm.junit.bootstrap-wasm-gc", bootstrapWasmGCEnabled.toString())
    systemProperty("teavm.junit.bootstrap-wasm-gc.runner", browser)
    if (bootstrapWasmGCEnabled) {
        if (bootstrapWasmGCPrebuiltCompiler != null) {
            systemProperty("teavm.junit.bootstrap-wasm-gc.compiler",
                    rootProject.file(bootstrapWasmGCPrebuiltCompiler).absolutePath)
        } else {
            inputs.files(bootstrapCompiler)
            val compilerFiles = bootstrapCompiler.incoming.files
            jvmArgumentProviders.add(CommandLineArgumentProvider {
                listOf("-Dteavm.junit.bootstrap-wasm-gc.compiler=" + compilerFiles.singleFile.absolutePath)
            })
        }
    }

    systemProperty("teavm.junit.c", localProperties.get("teavm.tests.c").orElse("true").get())
    systemProperty("teavm.junit.c.compiler", localProperties.get("teavm.tests.c.compiler")
            .orElse(defaultCCompiler).get())
    systemProperty("teavm.junit.c.runWrapper", optionalCommand("teavm.tests.c.runWrapper", defaultCRunWrapper))
    systemProperty("teavm.junit.c.envScript", optionalCommand("teavm.tests.c.envScript", defaultCEnvScript))
    systemProperty("teavm.junit.c.shortFileNames", localProperties.get("teavm.tests.c.shortFileNames")
        .getOrElse(isWindowsOs.toString()))

    systemProperty("teavm.junit.c.runtimeAsync", localProperties.get("teavm.tests.c.runtimeAsync")
        .orElse("true").get())
    systemProperty("teavm.junit.wasm-gc.runtimeAsync", localProperties.get("teavm.tests.wasm-gc.runtimeAsync")
        .orElse("false").get())

    val dependencies = configurations.testRuntimeClasspath.get()
            .incoming.resolutionResult.allDependencies
            .asSequence()
            .filterIsInstance<ResolvedDependencyResult>()
            .map { it.requested }
            .filterIsInstance<ProjectComponentSelector>()
            .map { project.rootProject.project(it.projectPath) }
    val projects = dependencies + project
    val dirs = projects.map { it.layout.projectDirectory }.flatMap {
        sequenceOf(
                it.dir("src/main/java"),
                it.dir("src/test/java")
        )
    }
    systemProperty("teavm.junit.sourceDirs", dirs
            .map { it.asFile.absolutePath }
            .joinToString(File.pathSeparator))

    maxParallelForks = (Runtime.getRuntime().availableProcessors() * 2 / 3).coerceAtLeast(1)
    maxHeapSize = "800m"
    useJUnitPlatform()
}

tasks.withType<KotlinJvmCompile>().configureEach {
    jvmTargetValidationMode.set(JvmTargetValidationMode.IGNORE)
}