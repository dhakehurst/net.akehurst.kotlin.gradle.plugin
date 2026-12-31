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
@file:OptIn(org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI::class)

package net.akehurst.kotlin.gradle.plugin.exportPublic

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.backend.wasm.ir2wasm.getRuntimeClass
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.backend.js.utils.isJsExport
import org.jetbrains.kotlin.ir.backend.js.utils.realOverrideTarget
import org.jetbrains.kotlin.ir.builders.irAnnotation
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.getArrayElementType
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

class ExportPublicIrGenerationExtension(
    private val messageCollector: MessageCollector,
    private val exportPatterns: List<String>,
    private val excludePatterns: List<String> = emptyList(),
    /** whether Kotlin/JS compiles Long as a JavaScript bigint (-Xes-long-as-bigint); only then can Long be exported */
    private val longAsBigInt: Boolean = false
) : IrGenerationExtension {

    companion object {
        //val javaPackageFqn = FqName.fromSegments(listOf("java"))
        val kotlinCollectionsPackageFqn = FqName.fromSegments(listOf("kotlin", "collections"))
        val kotlinReflectPackageFqn = FqName.fromSegments(listOf("kotlin", "reflect"))
        val deprecatedFqName = FqName("kotlin.Deprecated")
        val jsNameFqName = FqName("kotlin.js.JsName")
    }

    private val exportPatternsRegex = exportPatterns.mapNotNull {
        if (it.isBlank()) {
            null
        } else {
            it.toRegexFromGlob('.')
        }
    }

    private val excludePatternsRegex = excludePatterns.filter { it.isNotBlank() }.map { it.toRegexFromGlob('.') }

    private val exportableCache = mutableMapOf<Any, Boolean>()
    private lateinit var irBuiltIns: IrBuiltIns

    /** the classes declared in the module being compiled, the only ones whose export this plug-in decides */
    private val moduleClasses = mutableSetOf<IrClass>()

    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        irBuiltIns = pluginContext.irBuiltIns
        moduleFragment.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitClass(declaration: IrClass) {
                moduleClasses += declaration
                super.visitClass(declaration)
            }
        })

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "Exporting declarations that match one of: ${exportPatterns.map { "'$it'" }}"
        )
        if (excludePatterns.isNotEmpty()) messageCollector.report(
            CompilerMessageSeverity.INFO,
            "Not exporting declarations that match one of: ${excludePatterns.map { "'$it'" }}"
        )
        messageCollector.report(
            CompilerMessageSeverity.LOGGING,
            "Exporting declarations from files: ${moduleFragment.files.joinToString(separator = "\n") { "  ${it.path}" }}"
        )

        val jsExportSymbol =
            pluginContext.finderForBuiltins().findConstructors(ClassId(FqName("kotlin.js"), Name.identifier("JsExport"))).first()
        val jsExportIgnoreSymbol =
            pluginContext.finderForBuiltins().findConstructors(ClassId(FqName("kotlin.js"), FqName("JsExport.Ignore"), false)).first()

        val exportVisitor = object : IrElementTransformerVoid() {
            private val <E : IrAnnotationContainer> List<E>.asLineSeparatedString
                get() = this.joinToString(
                    prefix = ":\n",
                    separator = "\n"
                ) { "  - ${it.signatureString}" }

            private fun checkIf(
                level: CompilerMessageSeverity,
                test: () -> Boolean,
                lazyMessage: () -> String
            ): Boolean {
                return if (test.invoke()) {
                    messageCollector.report(level, lazyMessage.invoke())
                    true
                } else {
                    false
                }
            }

            // A declaration that the user asked to export (it matches exportPatterns, or there are none,
            // and it is not excluded) but that cannot be exported: a warning that says how to resolve it.
            private fun checkIfNotExportable(qName: String, test: () -> Boolean, lazyMessage: () -> String): Boolean =
                checkIf(CompilerMessageSeverity.STRONG_WARNING, test) {
                    "${lazyMessage()}\n  To resolve this, change the code so that it can be exported (for example, " +
                        "give overloaded functions distinct names, or use @JsName), or add '$qName' to exportPublic.excludePatterns."
                }

            private fun checkIfError(test: () -> Boolean, lazyMessage: () -> String): Boolean = checkIf(CompilerMessageSeverity.ERROR, test, lazyMessage)

            private fun checkIfInfo(test: () -> Boolean, lazyMessage: () -> String): Boolean =
                checkIf(CompilerMessageSeverity.INFO, test, lazyMessage)

            private fun checkIfLog(test: () -> Boolean, lazyMessage: () -> String): Boolean =
                checkIf(CompilerMessageSeverity.LOGGING, test, lazyMessage)

            override fun visitClass(declaration: IrClass): IrStatement = try {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING,
                    "Checking class for export: ${declaration.kotlinFqName}"
                )
                val msg = "Will not export ${declaration.kotlinFqName},"
                when {
                    checkIfLog(
                        { declaration.isPublic.not() },
                        { "$msg it is not a public class" }) -> super.visitClass(declaration)

                    checkIfInfo(
                        { declaration.isDeprecated },
                        { "$msg it is deprecated" }) -> super.visitClass(declaration)
                    //checkIfLog({ declaration.isTopLevel.not() }, { "$msg it is not a top-level class" }) -> super.visitClass(declaration)
                    checkIfInfo(
                        { declaration.isJsExport() },
                        { "$msg it is already exported by annotation" }) -> super.visitClass(declaration)

                    checkIfInfo(
                        { noPatternsOrMatchesOn(declaration.kotlinFqName.asString(), exportPatternsRegex).not() },
                        { "$msg it is not matched by the glob filter" }) -> super.visitClass(declaration)

                    checkIfInfo(
                        { matchesAnyOf(declaration.kotlinFqName.asString(), excludePatternsRegex) },
                        { "$msg it is matched by excludePatterns" }) -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isExpect },
                        { "$msg it is an 'expect' class" }) -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isExternal },
                        { "$msg it is an 'external' class" }) -> super.visitClass(declaration)

                    checkIfError(
                        { declaration.wrapsLongWithoutBigInt },
                        {
                            "$msg it is a 'value' class that wraps Long, and Long can be exported only as a JavaScript bigint." +
                                "\n  To resolve this, add the compiler argument -Xes-long-as-bigint to this module and to every module " +
                                "that links it, or add '${declaration.kotlinFqName}' to exportPublic.excludePatterns."
                        }) -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isAnnotationClass },
                        { "$msg it is an annotation class" }) -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.nonExportableSuperTypes.isNotEmpty() },
                        { "$msg it has superTypes that are not exportable ${declaration.nonExportableSuperTypes.asLineSeparatedString}" })
                    -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(), { declaration.nonExportableConstructors.isNotEmpty() },
                        { "$msg it has constructors that are not exportable ${declaration.nonExportableConstructors.asLineSeparatedString}" })
                        -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(), { declaration.nonExportableProperties.isNotEmpty() },
                        { "$msg it has properties that are not exportable ${declaration.nonExportableProperties.asLineSeparatedString}" })
                    -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(), { declaration.nonExportableMethods.isNotEmpty() },
                        { "$msg it has methods that are not exportable ${declaration.nonExportableMethods.asLineSeparatedString}" })
                    -> super.visitClass(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(), { declaration.overloadedMethods.isNotEmpty() },
                        { "$msg it has overloaded methods which could cause a call ambiguity in JavaScript ${declaration.overloadedMethods.asLineSeparatedString}" })
                    -> super.visitClass(declaration)

                    else -> {
                        messageCollector.report(
                            CompilerMessageSeverity.INFO,
                            "Exporting: ${declaration.kotlinFqName}"
                        )
                        val cc = DeclarationIrBuilder(
                            pluginContext,
                            declaration.symbol
                        ).irAnnotation(jsExportSymbol, emptyList())
                        declaration.annotations += cc
                        declaration.declarations.forEach { ignoreIfNotExportable(declaration, it) }
                        super.visitClass(declaration)
                    }
                }
            } catch (t: Throwable) {
                messageCollector.report(
                    CompilerMessageSeverity.ERROR,
                    "Error exporting class : ${declaration.kotlinFqName} - $t"
                )
                super.visitClass(declaration)
            }

            /**
             * Members of a class that the plug-in exports which @JsExport in source would reject. Through the plug-in the
             * compiler does not reject them; it renames secondary constructors and leaves out extension properties without
             * saying so. Instead, they are marked @JsExport.Ignore, with a warning, or with an info message when they match
             * excludePatterns.
             */
            private fun ignoreIfNotExportable(owner: IrClass, member: IrDeclaration) {
                val (qName, reason) = when {
                    member is IrConstructor && member.isPublic && member.isIgnoredSecondaryConstructor ->
                        "${owner.kotlinFqName}.<init>" to "a secondary constructor without @JsName"

                    member is IrProperty && member.isPublic && member.isFakeOverride.not() && member.isExtension ->
                        "${owner.kotlinFqName}.${member.name}" to "an extension property"

                    member is IrProperty && member.isPublic && member.isFakeOverride.not() && member.type.usesNonExportedValueClass ->
                        "${owner.kotlinFqName}.${member.name}" to "of a 'value' class type that is not exported"

                    member is IrSimpleFunction && member.isPublic && member.usesNonExportedValueClass ->
                        "${owner.kotlinFqName}.${member.name}" to "using a 'value' class type that is not exported"

                    else -> return
                }
                val msg = "Will not export ${(member as IrAnnotationContainer).signatureString}, it is $reason"
                if (matchesAnyOf(qName, excludePatternsRegex)) {
                    messageCollector.report(CompilerMessageSeverity.INFO, "$msg; it is matched by excludePatterns")
                } else {
                    messageCollector.report(
                        CompilerMessageSeverity.STRONG_WARNING,
                        "$msg\n  To resolve this, change the code so that it can be exported, or add '$qName' to exportPublic.excludePatterns."
                    )
                }
                (member as IrMutableAnnotationContainer).annotations +=
                    DeclarationIrBuilder(pluginContext, (member as IrSymbolOwner).symbol).irAnnotation(jsExportIgnoreSymbol, emptyList())
            }

            override fun visitFunction(declaration: IrFunction): IrStatement = try {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING,
                    "Checking function for export: ${declaration.kotlinFqName}"
                )
                val msg = "Will not export ${declaration.kotlinFqName},"
                when {
                    checkIfLog(
                        { declaration.isPublic.not() },
                        { "$msg it is not a public function" }) -> super.visitFunction(declaration)

                    checkIfInfo(
                        { declaration.isDeprecated },
                        { "$msg it is deprecated" }) -> super.visitFunction(declaration)

                    checkIfLog(
                        { declaration.isTopLevel.not() },
                        { "$msg it is not a top-level function" }) -> super.visitFunction(declaration)

                    checkIfLog(
                        { true == (declaration as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.type?.usesNonExportedValueClass },
                        { "$msg it is an accessor of a property of a 'value' class type that is not exported" }) -> super.visitFunction(declaration)

                    checkIfInfo(
                        { declaration.isJsExport() },
                        { "$msg it is already exported by annotation" }) -> super.visitFunction(declaration)

                    checkIfInfo(
                        { noPatternsOrMatchesOn(declaration.kotlinFqName.asString(), exportPatternsRegex).not() },
                        { "$msg not matched by the glob filter" }) -> super.visitFunction(declaration)

                    checkIfInfo(
                        { matchesAnyOf(declaration.kotlinFqName.asString(), excludePatternsRegex) },
                        { "$msg it is matched by excludePatterns" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isExpect },
                        { "$msg it is an 'expect' function" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isExternal },
                        { "$msg it is an 'external' function" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.isInline },
                        { "$msg it is an 'inline' function" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.returnType.isExportable.not() },
                        { "$msg it has a non-exportable return type" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { null != declaration.dispatchReceiverParameter && declaration.dispatchReceiverParameter!!.type.isExportable.not() },
                        { "$msg it has a non-exportable dispatch receiver parameter" }) -> super.visitFunction(
                        declaration
                    )

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        //{ null != declaration.extensionReceiverParameter && declaration.extensionReceiverParameter!!.type.isExportable.not() },
                        { declaration.parameters.any { it.kind == IrParameterKind.ExtensionReceiver && it.type.isExportable.not() } },
                        { "$msg it has a non-exportable extension receiver parameter" }) -> super.visitFunction(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.parameters.all { it.type.isExportable }.not() },
                        { "$msg it has a non-exportable parameter" }) -> super.visitFunction(declaration)

                    else -> {
                        messageCollector.report(
                            CompilerMessageSeverity.INFO,
                            "Exporting: ${declaration.signatureString}"
                        )
                        val cc = DeclarationIrBuilder(pluginContext, declaration.symbol).irAnnotation(
                            jsExportSymbol,
                            emptyList()
                        )
                        declaration.annotations += cc
                        super.visitFunction(declaration)
                    }
                }
            } catch (t: Throwable) {
                messageCollector.report(
                    CompilerMessageSeverity.ERROR,
                    "Error exporting function : ${declaration.kotlinFqName} - $t"
                )
                super.visitFunction(declaration)
            }

            override fun visitProperty(declaration: IrProperty): IrStatement = try {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING,
                    "Checking property for export: ${declaration.kotlinFqName}"
                )
                val msg = "Will not export ${declaration.kotlinFqName}, it is"
                when {
                    checkIfLog(
                        { declaration.isPublic.not() },
                        { "$msg not a public property" }) -> super.visitProperty(declaration)

                    checkIfInfo(
                        { declaration.isDeprecated },
                        { "$msg deprecated" }) -> super.visitProperty(declaration)

                    checkIfLog(
                        { declaration.isTopLevel.not() },
                        { "$msg not a top-level property" }) -> super.visitProperty(declaration)

                    checkIfInfo(
                        { declaration.isJsExport() },
                        { "$msg already exported by annotation" }) -> super.visitProperty(declaration)

                    checkIfInfo({ declaration.isExpect }, { "$msg an 'expect' property" }) -> super.visitProperty(
                        declaration
                    )

                    checkIfInfo(
                        { declaration.isExternal },
                        { "$msg an 'external' property" }) -> super.visitProperty(declaration)

                    checkIfInfo(
                        { noPatternsOrMatchesOn(declaration.kotlinFqName.asString(), exportPatternsRegex).not() },
                        { "$msg not matched by the glob filter" }) -> super.visitProperty(declaration)

                    checkIfInfo(
                        { matchesAnyOf(declaration.kotlinFqName.asString(), excludePatternsRegex) },
                        { "$msg matched by excludePatterns" }) -> super.visitProperty(declaration)

                    checkIfNotExportable(declaration.kotlinFqName.asString(),
                        { declaration.type.usesNonExportedValueClass },
                        { "$msg of a 'value' class type that is not exported" }) -> super.visitProperty(declaration)

                    else -> {
                        messageCollector.report(
                            CompilerMessageSeverity.INFO,
                            "Exporting: ${declaration.signatureString}"
                        )
                        val cc = DeclarationIrBuilder(
                            pluginContext,
                            declaration.symbol
                        ).irAnnotation(jsExportSymbol, emptyList())
                        declaration.annotations += cc
                        super.visitProperty(declaration)
                    }
                }
            } catch (t: Throwable) {
                messageCollector.report(
                    CompilerMessageSeverity.ERROR,
                    "Error exporting property : ${declaration.kotlinFqName} - $t"
                )
                super.visitProperty(declaration)
            }
        }
        moduleFragment.transform(exportVisitor, null)

    }

    private fun matchesAnyOf(qName: String, patternsRegex: List<Regex>): Boolean =
        patternsRegex.any { it.matches(qName) }

    private fun noPatternsOrMatchesOn(qName: String, exportPatternsRegex: List<Regex>): Boolean =
        exportPatternsRegex.isEmpty() || exportPatternsRegex.any { it.matches(qName) }

    private val IrProperty.type: IrType
        get() = this.getter?.returnType ?: this.backingField?.type ?: error("property has no getter or backingField")

    private val IrProperty.isExportable: Boolean
        get() = try {
            when {
                this.isExpect -> false
                this.isExternal -> false
                null != this.getter?.dispatchReceiverParameter && this.getter?.dispatchReceiverParameter!!.type.isExportable.not() -> false
//                null != this.getter?.extensionReceiverParameter && this.getter?.extensionReceiverParameter!!.type.isExportable.not() -> false
                true == this.getter?.parameters?.any { it.kind == IrParameterKind.ExtensionReceiver && it.type.isExportable.not() } -> false
                this.type.usesNonExportedValueClass -> false
                else -> true //this.type.isExportable
            }
        } catch (t: Throwable) {
            messageCollector.report(
                CompilerMessageSeverity.STRONG_WARNING,
                "Exception in isExportable for property '${this.signatureString}': $t"
            )
            throw t
        }

    private val IrDeclarationWithVisibility.isPublic: Boolean get() = this.visibility == DescriptorVisibilities.PUBLIC

    /**
     * Deprecated declarations are not exported: JS has no deprecation warnings, and a deprecated forwarder
     * left for Kotlin callers would otherwise clash in JS with the declaration that replaces it.
     */
    private val IrAnnotationContainer.isDeprecated: Boolean get() = this.hasAnnotation(deprecatedFqName)
    private val IrFunction.isExportable: Boolean
        get() = try {
            when {
                this.isPublic.not() -> false
                this.isExpect -> false
                this.isExternal -> false
                this.isInline -> false
                //this.isSuspend -> false
                this.returnType.isExportable.not() -> false
                null != this.dispatchReceiverParameter && this.dispatchReceiverParameter!!.type.isExportable.not() -> false
                //null != this.extensionReceiverParameter && this.extensionReceiverParameter!!.type.isExportable.not() -> false
                this.parameters.any { it.kind == IrParameterKind.ExtensionReceiver && it.type.isExportable.not() } -> false
                else -> this.parameters.all { it.type.isExportable }
            }
        } catch (t: Throwable) {
            messageCollector.report(
                CompilerMessageSeverity.STRONG_WARNING,
                "Exception in isExportable for method/function '${this.signatureString}': $t"
            )
            throw t
        }

    private val IrClass.isPotentiallyExportable: Boolean
        get() {
            return when {
                this.isJsExport() -> true
                this.isExpect -> false
                this.isExternal -> false
                this.isAnnotationClass -> false
                this.isAnonymousObject -> false
                this.isEnumClass -> true //false
                else -> {
                    (this.visibility == DescriptorVisibilities.PUBLIC)
                }
            }
        }
    private val IrClass.isExportable: Boolean
        get() = try {
            when (exportableCache.containsKey(this)) {
                true -> exportableCache[this]!!
                false -> {
                    exportableCache[this] = true // top stop recursion & stop type from making itself not exportable
                    val exportable = when {
                        this.wrapsLongWithoutBigInt -> false
                        this.typeWith().isBuiltInExportable -> true
                        this.isPotentiallyExportable.not() -> false
                        this.nonExportableSuperTypes.isNotEmpty() -> false
                        this.nonExportableConstructors.isNotEmpty() -> false
                        this.nonExportableProperties.isNotEmpty() -> false
                        this.nonExportableMethods.isNotEmpty() -> false
                        else -> true
                    }
                    exportableCache[this] = exportable
                    exportable
                }
            }
        } catch (t: Throwable) {
            messageCollector.report(
                CompilerMessageSeverity.STRONG_WARNING,
                "Exception in isExportable for class '${this.kotlinFqName}': $t"
            )
            throw t
        }

    private val IrClass.nonExportableSuperTypes: List<IrType>
        get() = this.superTypes.filter {
            try {
                it.isExportable.not()
            } catch (t: Throwable) {
                messageCollector.report(
                    CompilerMessageSeverity.STRONG_WARNING,
                    "Exception in nonExportableSuperTypes for class '${it.getClass()?.kotlinFqName}': $t"
                )
                throw t
            }
        }
    private val IrClass.nonExportableProperties: List<IrProperty>
        get() =
            this.properties
                .filter { it.isPublic }
                .filter { (it.isFakeOverride.not() && (it.isExtension || it.type.usesNonExportedValueClass)).not() } // not exported, see ignoreIfNotExportable
                .filter {
                    try {
                        if (it.getter?.realOverrideTarget?.parentAsClass?.typeWith()?.isBuiltInExportable == true) {
                            false
                        } else {
                            it.isExportable.not()
                        }
                    } catch (t: Throwable) {
                        messageCollector.report(
                            CompilerMessageSeverity.STRONG_WARNING,
                            "Exception in nonExportableProperties for property '${it.signatureString}': $t"
                        )
                        throw t
                    }
                }.toList()

    private val IrClass.nonExportableConstructors: List<IrConstructor>
        get() = this.constructors
            .filter { it.isPublic }
            .filter { it.isIgnoredSecondaryConstructor.not() } // not exported, see ignoreIfNotExportable
            .filter {
                it.isExportable.not()
            }.toList()

    private val IrClass.nonExportableMethods: List<IrSimpleFunction>
        get() =
            this.functions
                .filter { it.isPublic }
                .filter { it.usesNonExportedValueClass.not() } // not exported, see ignoreIfNotExportable
                .filter {
                    try {
                        //messageCollector.report(CompilerMessageSeverity.STRONG_WARNING, "*** ${it.signatureString} real target isExportable ${it.realOverrideTarget.parentAsClass.isExportable}")
                        if (it.realOverrideTarget.parentAsClass.typeWith().isBuiltInExportable) {
                            false
                        } else {
                            it.isExportable.not()
                        }
                    } catch (t: Throwable) {
                        messageCollector.report(
                            CompilerMessageSeverity.STRONG_WARNING,
                            "Exception in nonExportableMethods for property '${it.signatureString}': $t"
                        )
                        throw t
                    }
                }.toList()

    private val IrClass.overloadedMethods: List<IrSimpleFunction>
        get() = this.functions
            .filter { it.isPublic }
            .filter { it.realOverrideTarget.parentAsClass.typeWith().isBuiltInExportable.not() }
            .groupBy { it.jsNameOrName } // overloads with different @JsName names do not clash in JS
            .filter { it.value.size != 1 }.values.flatten()

    /** the name a function has in JS: its @JsName if it has one, else its Kotlin name */
    private val IrFunction.jsNameOrName: String
        get() {
            val jsName = this.getAnnotation(jsNameFqName)
            val value = (jsName?.arguments?.getOrNull(0) as? IrConst)?.value as? String
            return value ?: this.name.asString()
        }


    private val IrType.isBuiltInExportable: Boolean
        get() = when {
            //this.isJavaType() -> false
            //this.isException() -> false
            this.isKClass() -> true

            this.isUnit() -> true
            this.isEnum() -> true
            this.isThrowable() -> true
//                            this.isDynamic() -> true
            this.isAny() -> true
            this.isString() -> true
            this.isStringClassType() -> true
            this.isBoolean() -> true
            this.isByte() -> true
            this.isShort() -> true
            this.isInt() -> true
            this.isFloat() -> true
            this.isDouble() -> true
            this.isBooleanArray() -> true
            this.isByteArray() -> true
            this.isShortArray() -> true
            this.isIntArray() -> true
            this.isFloatArray() -> true
            this.isDoubleArray() -> true
            this.isPrimitiveArray() -> true
            this.isArray() -> {
                val argument = (this as IrSimpleType).arguments.singleOrNull()
                if (null == argument) {
                    true
                } else {
                    this.getArrayElementType(irBuiltIns).isExportable// -> true
                }
            }

            this.isOneOfCollectionTypes() -> true  //TODO: needs a warning or a conversion when actually exporting!
            this.isOneOfMutableCollectionTypes() -> true  //TODO: needs a warning or a conversion when actually exporting!
            else -> false
        }

    private val IrType.isExportable: Boolean
        get() {
            return when (exportableCache.containsKey(this)) {
                true -> exportableCache[this]!!
                false -> {
                    exportableCache[this] = true // top stop recursion
                    val exportable = when {
                        //this.isTypeParameter() -> true
                        this.hasStarProjections -> false
                        this.usesNonExportedValueClass -> false
                        this.isBuiltInExportable -> true
                        this.isJsExport() -> true
                        this.isDynamic() -> true
                        this.getRuntimeClass(irBuiltIns).isExportable -> true
                        else -> true //false
                    }
                    exportableCache[this] = exportable
                    exportable
                }
            }
        }

    private val IrConstructor.isIgnoredSecondaryConstructor: Boolean
        get() = this.isPrimary.not() && this.hasAnnotation(jsNameFqName).not()

    /** a declared (not inherited) method whose return or parameter types use a 'value' class that is not exported */
    private val IrSimpleFunction.usesNonExportedValueClass: Boolean
        get() = this.isFakeOverride.not() && (
            this.returnType.usesNonExportedValueClass ||
                this.parameters.any { IrParameterKind.DispatchReceiver != it.kind && it.type.usesNonExportedValueClass }
            )

    private val IrProperty.isExtension: Boolean
        get() = true == this.getter?.parameters?.any { it.kind == IrParameterKind.ExtensionReceiver }

    private val IrClass.wrapsLongWithoutBigInt: Boolean
        get() = this.isValue && longAsBigInt.not() &&
            true == (this.valueClassRepresentation as? InlineClassRepresentation<IrSimpleType>)?.underlyingType?.let { it.makeNotNull().isLong() }

    /**
     * A 'value' class of the module being compiled that will not be exported. JavaScript gets its underlying value, so
     * a declaration with this type would have the wrong type in the generated TypeScript (the class's exported
     * interfaces, while JavaScript gets, for example, a string). Value classes of other modules are not checked:
     * the generated TypeScript gives them the type 'any'.
     */
    private val IrType.usesNonExportedValueClass: Boolean
        get() {
            val cls = this.classOrNull?.owner
            val self = null != cls && cls.isValue && cls in moduleClasses && cls.willBeExported.not()
            return self || ((this as? IrSimpleType)?.arguments?.any { true == (it as? IrTypeProjection)?.type?.usesNonExportedValueClass } ?: false)
        }

    /** whether the class is exported, by annotation or by this plug-in; the same tests as in visitClass, without the messages */
    private val IrClass.willBeExported: Boolean
        get() = when {
            this.isJsExport() -> true
            this.isPublic.not() -> false
            this.isDeprecated -> false
            noPatternsOrMatchesOn(this.kotlinFqName.asString(), exportPatternsRegex).not() -> false
            matchesAnyOf(this.kotlinFqName.asString(), excludePatternsRegex) -> false
            this.isExpect || this.isExternal || this.isAnnotationClass -> false
            this.isExportable.not() -> false
            this.overloadedMethods.isNotEmpty() -> false
            else -> true
        }

    private val IrType.hasStarProjections: Boolean
        get() = when (this) {
            is IrSimpleType -> {
                this.arguments.any {
                    when (it) {
                        is IrStarProjection -> true
                        is IrTypeProjection -> it.type.hasStarProjections
                    }
                }
            }

            else -> false
        }

    private val IrAnnotationContainer.signatureString
        get() = when (this) {
            is IrType -> this.signatureString
            is IrProperty -> "${this.getter?.realOverrideTarget?.parent?.kotlinFqName}::${this.name.asString()}: ${this.type.signatureString}"
            is IrFunction -> {
                val owner = this.realOverrideTarget.parent.kotlinFqName
                val fname = this.name.asString()
                val params = this.parameters.joinToString {
                    val pn = it.name.asString()
                    val pt = it.type.signatureString
                    val pnl = if (it.type.isNullable()) "?" else ""
                    "$pn:$pt$pnl"
                }
                val type: String = this.returnType.signatureString
                "$owner::$fname($params):$type"
            }

            else -> this.toString()
        }

    private val IrType.signatureString: String
        get() {
            val cls = this.getClass()
            return if (null == cls) {
                this.toString()
            } else {
                val typeArgs = when {
                    this is IrSimpleType -> when {
                        this.arguments.isEmpty() -> ""
                        else -> this.arguments.joinToString(prefix = "<", postfix = ">") { it.render() }
                    }

                    else -> ""
                }
                cls.kotlinFqName.asString() + typeArgs
            }
        }

    private inline fun IrType.isTypeFromPackage(pkg: FqName, namePredicate: (Name) -> Boolean): Boolean {
        if (this is IrSimpleType) {
            val classClassifier = classifier as? IrClassSymbol ?: return false
            if (!namePredicate(classClassifier.owner.name)) return false
            val parent = classClassifier.owner.parent as? IrPackageFragment ?: return false
            return parent.packageFqName == pkg
        } else return false
    }

    /*
    fun IrType.isJavaType(): Boolean {
        if (this is IrSimpleType) {
            val classClassifier = classifier as? IrClassSymbol ?: return false
            val parent = classClassifier.owner.parent as? IrPackageFragment ?: return false
            return parent.fqName == javaPackageFqn
        } else {
            return false
        }
    }
*/

    fun IrType.isEnum(): Boolean = isTypeFromPackage(kotlinPackageFqn) { name -> name.asString() == "Enum" }

    //fun IrType.isException(): Boolean = isTypeFromPackage(kotlinPackageFqn) { name -> name.asString() == "Exception" }

    fun IrType.isList(): Boolean = isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "List" }
    fun IrType.isMutableList(): Boolean =
        isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "MutableList" }

    fun IrType.isSet(): Boolean = isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "Set" }
    fun IrType.isMutableSet(): Boolean =
        isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "MutableSet" }

    fun IrType.isMap(): Boolean = isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "Map" }
    fun IrType.isMutableMap(): Boolean =
        isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "MutableMap" }

    fun IrType.isCollection(): Boolean =
        isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "Collection" }

    fun IrType.isMutableCollection(): Boolean =
        isTypeFromPackage(kotlinCollectionsPackageFqn) { name -> name.asString() == "MutableCollection" }

    fun IrType.isOneOfCollectionTypes(): Boolean = isCollection() || isList() || isSet() || isMap()
    fun IrType.isOneOfMutableCollectionTypes(): Boolean =
        isMutableCollection() || isMutableList() || isMutableSet() || isMutableMap()

    fun IrType.isKClass(): Boolean = isTypeFromPackage(kotlinReflectPackageFqn) { name -> name.asString() == "KClass" }
    fun IrType.isDynamic(): Boolean = this is IrDynamicType

    val IrProperty.kotlinFqName: FqName get() = this.parent.kotlinFqName.child(this.name)
}
