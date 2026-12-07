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
import java.io.RandomAccessFile

/**
 * A Gradle build in [dir] that gets the plug-in under test from the repository it was published to by the functionalTest task.
 * It runs with the Gradle distribution that the functionalTest task resolved, and it verifies its own downloads with a copy
 * of this repository's gradle/verification-metadata.xml and keyring (DEP-02).
 */
class TestBuild(val dir: File) {

    companion object {
        val repo: String = System.getProperty("functionalTest.repo")
        val pluginVersion: String = System.getProperty("functionalTest.pluginVersion")
        val kotlinVersion: String = System.getProperty("functionalTest.kotlinVersion")
        private val gradleDistribution = File(System.getProperty("functionalTest.gradleDistribution"))
        private val testKitDir = File(System.getProperty("functionalTest.testKitDir"))
        private val verificationDir = File(System.getProperty("functionalTest.verificationDir"))
        private val writeVerificationMetadata: String? = System.getProperty("functionalTest.writeVerificationMetadata")

        private const val PLUGIN_GROUP = "net.akehurst.kotlin.gradle.plugin"
        private const val VERIFICATION_FILES_LOCK = "verification.functionalTest.lock"

        // The plug-in under test is a SNAPSHOT that this build has just published, so it has no checksum. Only the copy in
        // the test build trusts it, and only the functional-test repository can supply its group.
        private const val TRUST_PLUGIN_UNDER_TEST =
            "<trust group=\"^net[.]akehurst[.]kotlin[.]gradle[.]plugin($|[.].*)\" regex=\"true\" reason=\"The plug-in under test, published by this build\"/>"

        /** The entries that a test build writes for the plug-in under test: they are not kept. */
        private val PLUGIN_UNDER_TEST_COMPONENTS =
            Regex("""\n\s*<component group="\Q$PLUGIN_GROUP\E[^"]*" .*?</component>""", RegexOption.DOT_MATCHES_ALL)
    }

    init {
        val localRepo = """maven { url = uri("${File(repo).toURI()}") }"""
        file("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    exclusiveContent {
                        forRepository { $localRepo }
                        filter { includeGroupAndSubgroups("$PLUGIN_GROUP") }
                    }
                    // Maven Central first, as in this build: the Plugin Portal's copies of the Kotlin plug-in marker POMs
                    // differ from Central's, which gradle/verification-metadata.xml records.
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositories {
                    exclusiveContent {
                        forRepository { $localRepo }
                        filter { includeGroupAndSubgroups("$PLUGIN_GROUP") }
                    }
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

    /** Copies the verification files into the test build, with the trust for the plug-in under test added. */
    private fun copyVerificationFilesIn() {
        val metadata = verificationDir.resolve("verification-metadata.xml").readText()
        check(metadata.contains("<trusted-artifacts>")) { "no <trusted-artifacts> in verification-metadata.xml" }
        file("gradle/verification-metadata.xml").writeText(
            metadata.replaceFirst("<trusted-artifacts>", "<trusted-artifacts>\n         $TRUST_PLUGIN_UNDER_TEST")
        )
        verificationDir.resolve("verification-keyring.keys").copyTo(file("gradle/verification-keyring.keys"), overwrite = true)
    }

    /** Copies the verification files that the test build has written back into this repository, without the added trust. */
    private fun copyVerificationFilesOut() {
        val metadata = file("gradle/verification-metadata.xml").readText()
        val trustLine = Regex("""\n\s*\Q$TRUST_PLUGIN_UNDER_TEST\E""")
        check(trustLine.containsMatchIn(metadata)) { "the test build removed the trust for the plug-in under test" }
        verificationDir.resolve("verification-metadata.xml").writeText(
            metadata.replaceFirst(trustLine, "").replace(PLUGIN_UNDER_TEST_COMPONENTS, "")
        )
        // Only when the test build added a key: Gradle versions differ in how they order and encode the file, and a rewrite
        // without a new key would only add noise to the diff.
        val keyring = verificationDir.resolve("verification-keyring.keys")
        val written = file("gradle/verification-keyring.keys")
        val keptIds = keyIds(keyring)
        val writtenIds = keyIds(written)
        check(writtenIds.containsAll(keptIds)) { "the test build dropped keys from the keyring: ${keptIds - writtenIds}" }
        if (writtenIds != keptIds) {
            written.copyTo(keyring, overwrite = true)
        }
    }

    /** The ids of the keys in an exported keyring, from its "pub" lines. */
    private fun keyIds(keyring: File): Set<String> = keyring.readLines().filter { it.startsWith("pub ") }.map { it.trim() }.toSet()

    private fun runner(args: Array<out String>): GradleRunner {
        val write = when {
            null == writeVerificationMetadata -> emptyList()
            writeVerificationMetadata.contains("pgp") -> listOf("--write-verification-metadata", writeVerificationMetadata, "--export-keys")
            // --refresh-dependencies: an artefact already in the TestKit cache would otherwise get no entry,
            // and then fail on a fresh CI runner.
            else -> listOf("--write-verification-metadata", writeVerificationMetadata, "--refresh-dependencies")
        }
        return GradleRunner.create()
            .withGradleDistribution(gradleDistribution.toURI())
            .withTestKitDir(testKitDir)
            .withProjectDir(dir)
            .withArguments(args.toList() + write + "--stacktrace")
            .forwardOutput()
    }

    private fun run(args: Array<out String>, action: (GradleRunner) -> BuildResult): BuildResult {
        if (null == writeVerificationMetadata) {
            copyVerificationFilesIn()
            return action(runner(args))
        }
        // Test builds that write the verification files run one at a time, across all test tasks.
        val lock = verificationDir.resolveSibling(".gradle-build").resolve(VERIFICATION_FILES_LOCK).also { it.parentFile.mkdirs() }
        RandomAccessFile(lock, "rw").use { lockFile ->
            lockFile.channel.lock().use {
                copyVerificationFilesIn()
                try {
                    return action(runner(args))
                } finally {
                    copyVerificationFilesOut()
                }
            }
        }
    }

    fun build(vararg args: String): BuildResult = run(args) { it.build() }

    fun buildAndFail(vararg args: String): BuildResult = run(args) { it.buildAndFail() }
}
