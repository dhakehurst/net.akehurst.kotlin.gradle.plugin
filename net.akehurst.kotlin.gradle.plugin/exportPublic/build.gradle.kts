/*
 * Copyright (C) 2021 Dr. David H. Akehurst (https://dr.david.h.akehurst.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// *************************************************
//
// NOTE: This is a Kotlin compiler plugin. The Kotlin
// Gradle plugin fetches its jar from the user's project
// repositories, so users add gradlePluginPortal() there.
// It is published to the Gradle Plugin Portal only.
//
// *************************************************

// Lock the plug-in classpath of this build script too (buildscript-gradle.lockfile).
buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply true
    alias(libs.plugins.dokka) apply true
    alias(libs.plugins.buildconfig) apply true
    `java-gradle-plugin`
    `maven-publish`
    signing
    alias(libs.plugins.plugin.publish)
    alias(libs.plugins.kotlin.kapt) apply true
}

val kotlin_languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val kotlin_apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val jvmTargetVersion = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

dependencies {
    compileOnly("org.jetbrains.kotlin:kotlin-compiler-embeddable")
    implementation(kotlin("gradle-plugin-api"))
    compileOnly(libs.auto.service)
    kapt(libs.auto.service)

    testImplementation(kotlin("test-junit5"))
}

tasks.test {
    useJUnitPlatform()
}

// Build information baked into the plug-in: the version and the git commit it was built from. No
// wall-clock time, host or user, so a rebuild from the same commit gives identical jars (KMP-11).
// Where and when a release was built is recorded in its signed build provenance attestation.
buildConfig {
    // "unknown" without git or outside a git checkout; "-dirty" when there are uncommitted changes.
    fun git(vararg args: String): String = runCatching {
        providers.exec { commandLine("git", *args); isIgnoreExitValue = true }.standardOutput.asText.get().trim()
    }.getOrDefault("").ifEmpty { "unknown" }
    val dirty = git("status", "--porcelain").let { it != "unknown" }

    buildConfigField("String", "version", "\"${project.version}\"")
    buildConfigField("String", "gitCommit", "\"${git("rev-parse", "HEAD")}${if (dirty) "-dirty" else ""}\"")
    buildConfigField("String", "commitTime", "\"${git("log", "-1", "--format=%cI")}\"")
}
buildConfig {
    //val project = project(":kotlinx-gradle-plugin")
    packageName("${project.group}.${project.name}")
    className("KotlinPluginInfo")
    buildConfigField("String", "KOTLIN_PLUGIN_ID", "\"${project.group}.${project.name}\"")
    buildConfigField("String", "PROJECT_GROUP", "\"${project.group}\"")
    buildConfigField("String", "PROJECT_NAME", "\"${project.name}\"")
    buildConfigField("String", "PROJECT_VERSION", "\"${project.version}\"")
    // The plug-in is compiled against the internal IR API of exactly this Kotlin compiler version,
    // which changes between Kotlin releases. It fails the user's build on any other Kotlin version
    // (see KotlinVersionCheck), instead of failing later with an obscure compiler error (DEP-02).
    buildConfigField("String", "KOTLIN_VERSION", "\"${libs.versions.kotlin.get()}\"")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions>>().configureEach {
    compilerOptions {
        languageVersion.set(kotlin_languageVersion)
        apiVersion.set(kotlin_apiVersion)
        jvmTarget.set(jvmTargetVersion)
        // A new compiler warning fails the build (KMP-10). Keep a warning only with a
        // @Suppress and a comment saying why.
        allWarningsAsErrors.set(true)
    }
}

// Only the plug-in itself uses the compiler plug-in API; the test source sets do not have it on
// their classpath, where the opt-in would be an unresolved marker (a warning).
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") {
    compilerOptions.freeCompilerArgs.add("-opt-in=org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
}

gradlePlugin {
    website.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    vcsUrl.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    plugins {
        create(project.name) {
            id = "${project.group}.${project.name}"
            implementationClass = "${project.group}.${project.name}.ExportPublicGradlePlugin"
            displayName = project.name
            description = "Kotlin compiler plugin to 'JsExport' all public declarations"
            tags.set(listOf("JsExport", "kotlin", "javascript", "typescript", "kotlin-js", "kotlin-multiplatform"))
        }
    }
}

configure<PublishingExtension> {
    publications.withType<MavenPublication> {
        pom {
            name.set("Export Public Declarations")
            description.set("Kotlin compiler plugin to export all public declarations")
            url.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")

            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    name.set("Dr. David H. Akehurst")
                    email.set("dr.david.h@akehurst.net")
                }
            }
            scm {
                url.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
            }
        }
    }
}
