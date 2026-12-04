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
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class ConstantFirstComparisonTest {

    private fun findings(condition: String): List<String> {
        val code = """
            enum class Kind { ERROR, WARNING }
            const val MAX_SIZE = 10
            fun f(x: Int?, name: String, kind: Kind, other: Int) = $condition
        """.trimIndent()
        return ConstantFirstComparison(Config.empty).lint(code).map { it.message }
    }

    @Test
    fun constant_on_the_right_is_reported() {
        listOf(
            "x == null", "x != null", "x === null", "x !== null",
            "name == \"a\"", "other < 0", "other <= 1", "other > -1", "other >= 2L",
            "other == MAX_SIZE", "kind == Kind.ERROR", "(other) == (0)", "name != 'c'.toString() && other == 0"
        ).forEach { assertEquals(1, findings(it).size, it) }
    }

    @Test
    fun message_names_the_constant_and_the_fix() {
        assertEquals(listOf("Put the constant 'null' first: 'null == x'."), findings("x == null"))
    }

    @Test
    fun constant_first_or_no_constant_is_not_reported() {
        listOf(
            "null == x", "null != x", "\"a\" == name", "0 < other", "MAX_SIZE >= other", "Kind.ERROR == kind",
            "other == x", "1 == 2", "MAX_SIZE == 10", "name == \"\$other\"", "other + 1 == x",
            "name in listOf(\"a\")", "x ?: 0"
        ).forEach { assertEquals(0, findings(it).size, it) }
    }
}
