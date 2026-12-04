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
}

val kotlin_languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val kotlin_apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val jvmTargetVersion = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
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

dependencies {
    // compileOnly: the build that applies jsIntegration already has the Kotlin Gradle plugin; use its version, do not ship ours
    compileOnly(kotlin("gradle-plugin-api"))
    compileOnly(libs.kotlin.gradle.plugin)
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

gradlePlugin {
    website.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    vcsUrl.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    plugins {
        create(project.name) {
            id = "${project.group}.${project.name}"
            implementationClass = "${project.group}.${project.name}.JsIntegrationGradlePlugin"
            displayName = project.name
            description = "Gradle plugin to use Kotlin's node/yarn infrastructure for building"
            tags.set(listOf("kotlin", "javascript", "typescript", "kotlin-js", "kotlin-multiplatform", "node", "yarn"))
        }
    }
}

configure<PublishingExtension> {
    publications.withType<MavenPublication> {
        pom {
            name.set("jsIntegration")
            description.set("Gradle plugin to use Kotlin's node/yarn infrastructure for building")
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
