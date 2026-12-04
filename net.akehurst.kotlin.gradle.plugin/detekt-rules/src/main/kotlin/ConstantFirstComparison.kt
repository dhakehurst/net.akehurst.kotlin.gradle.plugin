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
package net.akehurst.kotlin.gradle.plugin.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * In a comparison, the constant comes first: `null == x`, `0 < count`, `"a" == name`, `MAX_SIZE >= size`.
 *
 * Reports a comparison (`==`, `!=`, `===`, `!==`, `<`, `<=`, `>`, `>=`) whose right-hand side is a
 * constant and whose left-hand side is not. Constants are recognised from the code alone, without
 * types: literals (numbers, characters, `true`, `false`, `null`), strings without templates, a
 * negated number, and names in UPPER_SNAKE_CASE (the naming convention for `const val` and for enum
 * entries), with or without a qualifier, such as `MAX_SIZE` or `Kind.ERROR`. A comparison of two
 * constants is not reported.
 */
class ConstantFirstComparison(config: Config) :
    Rule(
        config,
        "In a comparison, put the constant first, for example `null == x` rather than `x == null`."
    ) {
    override fun visitBinaryExpression(expression: KtBinaryExpression) {
        super.visitBinaryExpression(expression)
        val left = expression.left
        val right = expression.right
        if (expression.operationToken !in COMPARISONS || null == left || null == right) return
        if (isConstant(right) && !isConstant(left)) {
            val swapped = "${right.text} ${expression.operationReference.text} ${left.text}"
            report(Finding(Entity.from(expression), "Put the constant '${right.text}' first: '$swapped'."))
        }
    }

    private companion object {
        val COMPARISONS =
            setOf(
                KtTokens.EQEQ,
                KtTokens.EXCLEQ,
                KtTokens.EQEQEQ,
                KtTokens.EXCLEQEQEQ,
                KtTokens.LT,
                KtTokens.LTEQ,
                KtTokens.GT,
                KtTokens.GTEQ
            )
        val CONSTANT_NAME = Regex("[A-Z][A-Z0-9]*(_[A-Z0-9]+)*")

        fun isConstant(expression: KtExpression): Boolean = when (expression) {
            is KtParenthesizedExpression -> expression.expression?.let { isConstant(it) } ?: false
            is KtConstantExpression -> true
            is KtStringTemplateExpression -> !expression.hasInterpolation()
            is KtPrefixExpression -> isNegativeNumber(expression)
            is KtNameReferenceExpression -> CONSTANT_NAME.matches(expression.getReferencedName())
            is KtDotQualifiedExpression -> isQualifiedConstant(expression)
            else -> false
        }

        fun isNegativeNumber(expression: KtPrefixExpression): Boolean =
            KtTokens.MINUS == expression.operationToken && expression.baseExpression is KtConstantExpression

        fun isQualifiedConstant(expression: KtDotQualifiedExpression): Boolean {
            val selector = expression.selectorExpression
            return selector is KtNameReferenceExpression && CONSTANT_NAME.matches(selector.getReferencedName())
        }
    }
}
