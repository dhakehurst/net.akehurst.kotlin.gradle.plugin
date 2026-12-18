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
package net.akehurst.kotlin.gradle.plugin.exportPublic

import com.google.auto.service.AutoService
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.compiler.plugin.*
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.gradle.plugin.*
import org.jetbrains.kotlin.js.config.JSConfigurationKeys
import org.jetbrains.kotlin.konan.file.File

class ExportPublicGradlePlugin : KotlinCompilerPluginSupportPlugin {

    override fun getCompilerPluginId(): String = KotlinPluginInfo.KOTLIN_PLUGIN_ID

    override fun getPluginArtifact(): SubpluginArtifact = SubpluginArtifact(
        groupId = KotlinPluginInfo.PROJECT_GROUP,
        artifactId = KotlinPluginInfo.PROJECT_NAME,
        version = KotlinPluginInfo.PROJECT_VERSION
    )

    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean =
        kotlinCompilation.name == KotlinCompilation.MAIN_COMPILATION_NAME &&
                kotlinCompilation.target.platformType ==  KotlinPlatformType.js

    override fun apply(target: Project) {
        // Fails as soon as the Kotlin Gradle plug-in is applied, whichever order the plug-ins are applied in.
        target.plugins.withType(KotlinBasePlugin::class.java).configureEach { kotlinPlugin ->
            KotlinVersionCheck.mismatchMessage(kotlinPlugin.pluginVersion)?.let { throw GradleException(it) }
        }
        target.extensions.create(ExportPublicGradlePluginExtension.NAME, ExportPublicGradlePluginExtension::class.java)
    }

    override fun applyToCompilation(kotlinCompilation: KotlinCompilation<*>): Provider<List<SubpluginOption>> {
        val project = kotlinCompilation.target.project
        val extension = project.extensions.getByType(ExportPublicGradlePluginExtension::class.java)
        return project.provider {
            listOf(
                SubpluginOption(key = ExportPublicCommandLineProcessor.OPTION_exportPatterns, value = extension.exportPatterns.get().joinToString(separator = File.pathSeparator)),
                SubpluginOption(key = ExportPublicCommandLineProcessor.OPTION_excludePatterns, value = extension.excludePatterns.get().joinToString(separator = File.pathSeparator))
            )
        }
        //return project.provider { emptyList() }
    }
}

open class ExportPublicGradlePluginExtension(objects: ObjectFactory) {

    companion object {
        val NAME = "exportPublic"
    }

    /** Glob patterns of qualified names to export. Empty (the default): every public declaration. */
    val exportPatterns = objects.listProperty(String::class.java)

    /**
     * Glob patterns of qualified names that exportPublic does not export, even if exportPatterns matches
     * them. It only stops exportPublic adding the export: a declaration that has @JsExport itself is still
     * exported. Use it for declarations that cannot be exported to JavaScript: they then get an info
     * message, not a warning. A pattern for a class does not cover its nested classes; add `.**` for those.
     */
    val excludePatterns = objects.listProperty(String::class.java)

}

@AutoService(CommandLineProcessor::class)
class ExportPublicCommandLineProcessor : CommandLineProcessor {
    companion object {
         const val OPTION_exportPatterns = "exportPatterns"
        val ARG_exportPatterns = CompilerConfigurationKey<List<String>>(OPTION_exportPatterns)
        const val OPTION_excludePatterns = "excludePatterns"
        val ARG_excludePatterns = CompilerConfigurationKey<List<String>>(OPTION_excludePatterns)
    }

    override val pluginId: String = KotlinPluginInfo.KOTLIN_PLUGIN_ID

    override val pluginOptions: Collection<CliOption> = listOf(
        CliOption(
            optionName = OPTION_exportPatterns,
            valueDescription = "List<Glob-Pattern-String>",
            description = "items with qualified name that match the pattern will be exported",
            required = false,
        ),
        CliOption(
            optionName = OPTION_excludePatterns,
            valueDescription = "List<Glob-Pattern-String>",
            description = "items with qualified name that match the pattern will not be exported",
            required = false,
        )
    )

    override fun processOption(
        option: AbstractCliOption,
        value: String,
        configuration: CompilerConfiguration
    ) {
        return when (option.optionName) {
            OPTION_exportPatterns -> configuration.put(ARG_exportPatterns, value.split(File.pathSeparator).toList())
            OPTION_excludePatterns -> configuration.put(ARG_excludePatterns, value.split(File.pathSeparator).toList())
            else -> throw IllegalArgumentException("Unexpected config option ${option.optionName}")
        }
    }
}

@AutoService(CompilerPluginRegistrar::class)
class ExportPublicComponentRegistrar(
    private val defaultExportPatterns: List<String>
) : CompilerPluginRegistrar() {

    override val pluginId: String = KotlinPluginInfo.KOTLIN_PLUGIN_ID

    @Suppress("unused") // Used by service loader
    constructor() : this(
        defaultExportPatterns = emptyList()
    )

    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val messageCollector = configuration[CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY]!!//, MessageCollector.NONE)
        val exportPatterns = configuration.get(ExportPublicCommandLineProcessor.ARG_exportPatterns, defaultExportPatterns).filter { it.isNotBlank() }

        val excludePatterns = configuration.get(ExportPublicCommandLineProcessor.ARG_excludePatterns, emptyList()).filter { it.isNotBlank() }

        val longAsBigInt = configuration.getBoolean(JSConfigurationKeys.COMPILE_LONG_AS_BIGINT)

        IrGenerationExtension.registerExtension(ExportPublicIrGenerationExtension(messageCollector, exportPatterns, excludePatterns, longAsBigInt))

        //val enumToSealedClass = EnumToSealedClassIrGenerationExtension(messageCollector)
        //IrGenerationExtension.registerExtension(project, enumToSealedClass)

       // IrGenerationExtension.registerExtension(project, EnumUseToSealedClassUseIrGenerationExtension(messageCollector, enumToSealedClass.enumToSealedClassMap, enumToSealedClass.enumEntryToSealedClassObjectMap))
        //IrGenerationExtension.registerExtension(project, EnumUseToSealedClassUseIrGenerationExtension(messageCollector, mapOf(), mapOf()))
    }

}
