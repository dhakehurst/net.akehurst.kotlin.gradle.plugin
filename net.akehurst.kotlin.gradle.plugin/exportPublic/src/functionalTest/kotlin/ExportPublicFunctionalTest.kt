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
    /** Compiles the edge cases (src/functionalTest/resources/edge-cases) with the given build script additions. */
    private fun compileEdgeCases(extraConfig: String = "", expectFailure: Boolean = false): Pair<org.gradle.testkit.runner.BuildResult, String> {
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
            $extraConfig
            """.trimIndent()
        )
        build.file("src/commonMain/kotlin/test/exportPublic/commonMain.kt").writeText(resource("edge-cases/commonMain.kt"))
        build.file("src/jsMain/kotlin/test/exportPublic/jsMain.kt").writeText(resource("edge-cases/jsMain.kt"))
        val args = arrayOf("compileProductionLibraryKotlinJs", "-x", "jsProductionLibraryValidateGeneratedByCompilerTypeScript")
        val result = if (expectFailure) build.buildAndFail(*args) else build.build(*args)
        val dts = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".d.ts") }.joinToString("\n") { it.readText() }
        return result to dts
    }

    private fun declaredIn(dts: String, name: String) = Regex("""\b(class|interface|function) $name\b""").containsMatchIn(dts)

    /** Not exportable to JavaScript; each is skipped with a warning. */
    private val notExportable = listOf(
        "OverloadedMeths", "NonExpMeth", "WithStarProjectionFuncParam", "KotlinxReflect",
        "functionWithNonExportableParameter", "functionWithNonExportableExtensionReceiverParameter",
    )

    /**
     * Declarations that the plug-in must handle without breaking the compile: non-public, already exported,
     * objects, enums, value classes, overloads, star projections, KClass and KFunction types, type parameters,
     * expect/actual, `dynamic` and others (src/functionalTest/resources/edge-cases). These are the cases most
     * likely to break when the Kotlin compiler's internal API changes.
     */
    @Test
    fun exports_what_JavaScript_can_use_and_skips_the_rest() {
        val (result, dts) = compileEdgeCases()
        assertFalse("Error exporting" in result.output, "the plug-in reported an error:\n${result.output}")

        val exported = listOf(
            "APublicClass", "InnerClass", "AlreadyExportedClass", "AnObject", "AnEnum", "EnumProp", "WithNullableProp",
            "AException", "AThrowable", "AnAbstractClass", "WithAbstractProp", "WithInternalProperty",
            "OverloadedPrivateMeths", "WithTypeParameter", "IA", "IB", "expectedFunction", "withDynamic",
            "ValueClass", "WithVClsConstructor",
        )
        exported.forEach { assertTrue(declaredIn(dts, it), "$it must be exported:\n$dts") }
        listOf("APrivateClass", "AnInternalClass").forEach { assertFalse(declaredIn(dts, it), "$it is not public:\n$dts") }
        assertFalse("internalProp" in dts, "an internal property must not be exported:\n$dts")

        // Not exportable to JavaScript: skipped with a warning that names the declaration and says how to
        // resolve it, and the build goes on.
        notExportable.forEach {
            assertFalse(declaredIn(dts, it), "$it must not be exported:\n$dts")
            assertContains(result.output, "Will not export test.exportPublic.$it,")
            assertContains(result.output, "add 'test.exportPublic.$it' to exportPublic.excludePatterns")
        }
        assertContains(result.output, "give overloaded functions distinct names, or use @JsName")
    }

    /** With warnings as errors, a declaration that cannot be exported fails the build until it is excluded. */
    @Test
    fun excludePatterns_turns_the_warnings_off_so_warnings_as_errors_passes() {
        // The edge cases use @JsExport, which needs an opt-in; without it the compiler warns about that too.
        val werror = """
            kotlin {
                compilerOptions { allWarningsAsErrors.set(true) }
                sourceSets.all { languageSettings.optIn("kotlin.js.ExperimentalJsExport") }
            }
        """.trimIndent()
        val (failed, _) = compileEdgeCases(werror, expectFailure = true)
        // Every declaration that could not be exported is named in a warning; exclude exactly those. The
        // "add '<name>' to exportPublic.excludePatterns" text is only in the warning, not in the info message.
        val warned = Regex("""add '(test\.exportPublic\.\w+)' to exportPublic\.excludePatterns""").findAll(failed.output).map { it.groupValues[1] }.toSet()
        notExportable.forEach { assertTrue("test.exportPublic.$it" in warned, "no warning for $it:\n${failed.output}") }

        val excludes = warned.joinToString { "\"$it\"" }
        val (result, dts) = compileEdgeCases(
            """
            $werror
            exportPublic {
                excludePatterns.set(listOf($excludes))
            }
            """.trimIndent()
        )
        warned.forEach {
            assertFalse(declaredIn(dts, it.substringAfterLast('.')), "$it is excluded:\n$dts")
            assertFalse("add '$it' to exportPublic.excludePatterns" in result.output, "$it is excluded, so no warning:\n${result.output}")
        }
        assertTrue(declaredIn(dts, "APublicClass"), "APublicClass is not excluded:\n$dts")
    }

    @Test
    fun excludePatterns_wins_over_exportPatterns() {
        val dts = compileJsLibrary(
            """
            exportPublic {
                exportPatterns.set(listOf("test.**"))
                excludePatterns.set(listOf("test.other.*"))
            }
            """.trimIndent()
        )
        assertContains(dts, "class Greeter")
        assertFalse("class Other" in dts, "test.other.Other is excluded:\n$dts")
    }

    /** Compiles the value-class sources (src/functionalTest/resources/value-classes) as ES modules. */
    private fun compileValueClasses(extraConfig: String = "", source: String = resource("value-classes/jsMain.kt"), expectFailure: Boolean = false):
        Pair<org.gradle.testkit.runner.BuildResult, String> {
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
                    useEsModules()
                    binaries.library()
                    generateTypeScriptDefinitions()
                }
            }
            exportPublic {
                excludePatterns.set(listOf("test.vc.Hidden"))
            }
            $extraConfig
            """.trimIndent()
        )
        build.file("src/jsMain/kotlin/test/vc/jsMain.kt").writeText(source)
        val args = arrayOf("compileProductionLibraryKotlinJs", "-x", "jsProductionLibraryValidateGeneratedByCompilerTypeScript")
        val result = if (expectFailure) build.buildAndFail(*args) else build.build(*args)
        val dts = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".d.mts") }.joinToString("\n") { it.readText() }
        return result to dts
    }

    /**
     * Value classes are exported like other classes, so JavaScript gets objects of the exported class, not the
     * underlying value. The compiled module is run with Node.js (node on the PATH) by value-classes/check.mjs.
     */
    @Test
    fun exports_value_classes_as_classes() {
        val (result, dts) = compileValueClasses()
        assertFalse("Error exporting" in result.output, "the plug-in reported an error:\n${result.output}")

        assertContains(dts, "export declare class Label implements Named, Marker {")
        assertContains(dts, "get name(): Label;")
        assertContains(dts, "get nameN(): Nullable<Label>;")
        assertContains(dts, "get names(): KtList<Label>;")
        assertContains(dts, "export declare function roundTrip(n: Label): Label;")

        // members that @JsExport in source would reject: not exported, with a warning
        assertFalse("new_test_vc_Label" in dts, "a secondary constructor without @JsName must not be exported:\n$dts")
        assertFalse("shout" in dts, "an extension property must not be exported:\n$dts")
        assertContains(result.output, "it is a secondary constructor without @JsName")
        assertContains(result.output, "add 'test.vc.Label.<init>' to exportPublic.excludePatterns")
        assertContains(result.output, "add 'test.vc.Label.Companion.shout' to exportPublic.excludePatterns")

        // a value class that is not exported, and so neither is what uses it: TypeScript would get the wrong type
        assertFalse(declaredIn(dts, "Hidden"), "test.vc.Hidden is excluded:\n$dts")
        assertFalse(declaredIn(dts, "hiddenOf"), "hiddenOf uses a value class that is not exported:\n$dts")
        assertContains(result.output, "add 'test.vc.hiddenOf' to exportPublic.excludePatterns")
        assertFalse("hidden" in dts, "members that use test.vc.Hidden must not be exported:\n$dts")
        assertContains(result.output, "add 'test.vc.Holder.hidden' to exportPublic.excludePatterns")
        assertContains(result.output, "add 'test.vc.Holder.hiddenName' to exportPublic.excludePatterns")

        val module = dir.walkTopDown().single { it.isFile && it.name == "test-build.mjs" && "productionLibrary" in it.path }
        val check = dir.resolve("check.mjs").also { it.writeText(resource("value-classes/check.mjs")) }
        val node = ProcessBuilder("node", check.absolutePath, module.absolutePath).redirectErrorStream(true).start()
        val nodeOutput = node.inputStream.bufferedReader().readText()
        assertTrue(0 == node.waitFor(), "the JavaScript check failed:\n$nodeOutput")
        assertContains(nodeOutput, "value classes OK")
    }

    /** A value class that wraps Long can be exported only as a bigint (-Xes-long-as-bigint); without it the build fails. */
    @Test
    fun a_value_class_that_wraps_Long_needs_bigint() {
        val source = "package test.vc\nvalue class Id(val value: Long)\n"
        val (failed, _) = compileValueClasses(source = source, expectFailure = true)
        assertContains(failed.output, "Will not export test.vc.Id, it is a 'value' class that wraps Long")
        assertContains(failed.output, "-Xes-long-as-bigint")

        val (result, dts) = compileValueClasses(
            """
            kotlin {
                js { compilerOptions { freeCompilerArgs.add("-Xes-long-as-bigint") } }
            }
            """.trimIndent(),
            source = source
        )
        assertFalse("wraps Long" in result.output, result.output)
        assertContains(dts, "export declare class Id {")
        assertContains(dts, "get value(): bigint;")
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
