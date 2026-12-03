package net.akehurst.kotlin.gradle.plugin.exportPublic

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ExportPublicFunctionalTest {

    @TempDir
    lateinit var dir: File

    private val id = "net.akehurst.kotlin.gradle.plugin.exportPublic"

    /** A Kotlin/JS library with TypeScript definitions; returns the generated .d.ts after compiling it. */
    private fun compileJsLibrary(exportPublicConfig: String = ""): String {
        val build = TestBuild(dir)
        build.file("build.gradle.kts").writeText(
            """
            plugins {
                kotlin("multiplatform") version "${TestBuild.kotlinVersion}"
                id("$id") version "${TestBuild.pluginVersion}"
            }
            kotlin {
                js {
                    nodejs()
                    binaries.library()
                    generateTypeScriptDefinitions()
                }
            }
            $exportPublicConfig
            """.trimIndent()
        )
        build.file("src/jsMain/kotlin/test/api/Greeter.kt").writeText(
            """
            package test.api
            class Greeter(val name: String) {
                fun greet(): String = "Hello " + name
            }
            internal class Hidden
            """.trimIndent()
        )
        build.file("src/jsMain/kotlin/test/other/Other.kt").writeText(
            """
            package test.other
            class Other
            """.trimIndent()
        )
        // Only compiles. The TypeScript validation task that follows the compile would download Node.js,
        // yarn and npm packages, so it is excluded.
        build.build("compileProductionLibraryKotlinJs", "-x", "jsProductionLibraryValidateGeneratedByCompilerTypeScript")
        val dts = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".d.ts") }.toList()
        assertTrue(dts.isNotEmpty(), "no .d.ts file generated")
        return dts.joinToString("\n") { it.readText() }
    }

    @Test
    fun exports_public_declarations_without_JsExport() {
        val dts = compileJsLibrary()
        assertContains(dts, "class Greeter")
        assertContains(dts, "greet(): string")
        assertContains(dts, "class Other")
        assertFalse("Hidden" in dts, "internal class must not be exported:\n$dts")
    }

    @Test
    fun exports_only_declarations_that_match_exportPatterns() {
        val dts = compileJsLibrary(
            """
            exportPublic {
                exportPatterns.set(listOf("test.api.**"))
            }
            """.trimIndent()
        )
        assertContains(dts, "class Greeter")
        assertFalse("class Other" in dts, "test.other.Other does not match the pattern:\n$dts")
    }

    /**
     * Declarations that the plug-in must handle without breaking the compile: non-public, already exported,
     * objects, enums, value classes, overloads, star projections, KClass and KFunction types, type parameters,
     * expect/actual, `dynamic` and others (src/functionalTest/resources/edge-cases). These are the cases most
     * likely to break when the Kotlin compiler's internal API changes.
     */
    @Test
    fun exports_what_JavaScript_can_use_and_skips_the_rest() {
        val build = TestBuild(dir)
        build.file("build.gradle.kts").writeText(
            """
            plugins {
                kotlin("multiplatform") version "${TestBuild.kotlinVersion}"
                id("$id") version "${TestBuild.pluginVersion}"
            }
            kotlin {
                js {
                    nodejs()
                    binaries.library()
                    generateTypeScriptDefinitions()
                }
            }
            """.trimIndent()
        )
        build.file("src/commonMain/kotlin/test/exportPublic/commonMain.kt").writeText(resource("edge-cases/commonMain.kt"))
        build.file("src/jsMain/kotlin/test/exportPublic/jsMain.kt").writeText(resource("edge-cases/jsMain.kt"))
        val result = build.build("compileProductionLibraryKotlinJs", "-x", "jsProductionLibraryValidateGeneratedByCompilerTypeScript")
        val dts = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".d.ts") }.joinToString("\n") { it.readText() }
        assertFalse("Error exporting" in result.output, "the plug-in reported an error:\n${result.output}")

        fun declared(name: String) = Regex("""\b(class|interface|function) $name\b""").containsMatchIn(dts)
        val exported = listOf(
            "APublicClass", "InnerClass", "AlreadyExportedClass", "AnObject", "AnEnum", "EnumProp", "WithNullableProp",
            "AException", "AThrowable", "AnAbstractClass", "WithAbstractProp", "WithInternalProperty",
            "OverloadedPrivateMeths", "WithTypeParameter", "IA", "IB", "expectedFunction", "withDynamic",
        )
        exported.forEach { assertTrue(declared(it), "$it must be exported:\n$dts") }
        listOf("APrivateClass", "AnInternalClass").forEach { assertFalse(declared(it), "$it is not public:\n$dts") }
        assertFalse("internalProp" in dts, "an internal property must not be exported:\n$dts")

        // Not exportable to JavaScript: skipped with a warning that names the declaration, and the build goes on.
        val skipped = listOf(
            "ValueClass", "OverloadedMeths", "NonExpMeth", "WithStarProjectionFuncParam", "KotlinxReflect",
            "functionWithNonExportableParameter", "functionWithNonExportableExtensionReceiverParameter",
        )
        skipped.forEach {
            assertFalse(declared(it), "$it must not be exported:\n$dts")
            assertContains(result.output, "Will not export test.exportPublic.$it,")
        }
    }

    private fun resource(path: String): String =
        assertNotNull(javaClass.getResource("/$path"), "missing test resource $path").readText()

    @Test
    fun fails_on_another_Kotlin_version() {
        val build = TestBuild(dir)
        // Stands in for the Kotlin Gradle plug-in of another version, so the test needs no second Kotlin release.
        build.file("build.gradle.kts").writeText(
            """
            plugins {
                id("$id") version "${TestBuild.pluginVersion}"
            }
            class OtherKotlin : org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin {
                override val pluginVersion: String = "9.9.9"
                override fun apply(target: Project) {}
            }
            apply<OtherKotlin>()
            """.trimIndent()
        )
        val result = build.buildAndFail("help")
        assertContains(
            result.output,
            "exportPublic ${TestBuild.pluginVersion} works only with Kotlin ${TestBuild.kotlinVersion}, but this build uses Kotlin 9.9.9."
        )
    }
}
