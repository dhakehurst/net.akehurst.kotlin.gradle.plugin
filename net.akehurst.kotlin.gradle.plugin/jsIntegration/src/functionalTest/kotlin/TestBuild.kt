/*
 * Copyright (C) 2026 Dr. David H. Akehurst (https://dr.david.h.akehurst.net)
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
package net.akehurst.kotlin.gradle.plugin.jsIntegration

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import java.io.File

/** A Gradle build in [dir] that gets the plug-in under test from the repository it was published to by the functionalTest task. */
class TestBuild(val dir: File) {

    companion object {
        val repo: String = System.getProperty("functionalTest.repo")
        val pluginVersion: String = System.getProperty("functionalTest.pluginVersion")
        val kotlinVersion: String = System.getProperty("functionalTest.kotlinVersion")
    }

    init {
        file("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    maven { url = uri("${File(repo).toURI()}") }
                    gradlePluginPortal()
                    mavenCentral()
                }
            }
            dependencyResolutionManagement {
                repositories {
                    maven { url = uri("${File(repo).toURI()}") }
                    mavenCentral()
                }
            }
            rootProject.name = "test-build"
            """.trimIndent()
        )
        // keeps the memory of the test build and its Kotlin daemon small
        file("gradle.properties").writeText("org.gradle.jvmargs=-Xmx1g\nkotlin.daemon.jvmargs=-Xmx1g\n")
    }

    fun file(path: String): File = dir.resolve(path).also { it.parentFile.mkdirs() }

    private fun runner(vararg args: String): GradleRunner = GradleRunner.create()
        .withProjectDir(dir)
        .withArguments(*args, "--stacktrace")
        .forwardOutput()

    fun build(vararg args: String): BuildResult = runner(*args).build()

    fun buildAndFail(vararg args: String): BuildResult = runner(*args).buildAndFail()
}
