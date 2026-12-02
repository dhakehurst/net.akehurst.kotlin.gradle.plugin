package net.akehurst.kotlin.gradle.plugin.jsIntegration

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/**
 * Checks which tasks jsIntegration registers. The tasks are not run: they would download Node.js and
 * yarn and install npm packages.
 */
class JsIntegrationFunctionalTest {

    @TempDir
    lateinit var dir: File

    private fun build(jsIntegrationConfig: String): TestBuild {
        val build = TestBuild(dir)
        build.file("build.gradle.kts").writeText(
            """
            plugins {
                kotlin("multiplatform") version "${TestBuild.kotlinVersion}"
                id("net.akehurst.kotlin.gradle.plugin.jsIntegration") version "${TestBuild.pluginVersion}"
            }
            kotlin {
                js {
                    nodejs()
                    binaries.library()
                }
            }
            $jsIntegrationConfig
            """.trimIndent()
        )
        return build
    }

    @Test
    fun registers_install_and_command_tasks() {
        val result = build(
            """
            jsIntegration {
                nodeSrcDirectoryDev.set(layout.projectDirectory.dir("src/node"))
                nodeOutDirectoryDev.set(layout.buildDirectory.dir("node-dev"))
                nodeSrcDirectoryProd.set(layout.projectDirectory.dir("src/node"))
                nodeOutDirectoryProd.set(layout.buildDirectory.dir("node-prod"))
                developmentCommand.set(mapOf("dev" to "run build"))
                productionCommand.set(mapOf("prod" to "run build --prod"))
            }
            """.trimIndent()
        ).build("tasks", "--all")
        assertContains(result.output, "yarnInstallAllDev")
        assertContains(result.output, "yarnInstallAllProd")
        assertContains(result.output, "dev_jsIntegrationBuildDevelopment")
        assertContains(result.output, "prod_jsIntegrationBuildProduction")
    }

    @Test
    fun reports_missing_directories() {
        val result = build("").build("tasks", "--all")
        assertContains(result.output, "nodeSrcDirectoryProd && nodeOutDirectoryProd must both be defined")
        assertContains(result.output, "nodeSrcDirectoryDev && nodeOutDirectoryDev must both be defined")
        assertFalse("yarnInstallAllDev" in result.output)
    }
}
