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
package test.vc

sealed interface PossiblyQualifiedName {
    val value: String
}

interface PublicValueType

value class SimpleName(override val value: String) : PossiblyQualifiedName, PublicValueType {
    val length: Int get() = value.length

    // not exportable without @JsName: not exported, with a warning
    constructor(i: Int) : this(i.toString())

    companion object {
        // not exportable: not exported, with a warning
        val SimpleName.shout: String get() = value.uppercase()

        fun of(s: String): SimpleName = SimpleName(s)
    }
}

class Holder(val name: SimpleName, val nameN: SimpleName?, val names: List<SimpleName>) {
    val pqn: PossiblyQualifiedName get() = name

    fun withName(n: SimpleName): Holder = Holder(n, nameN, names)
}

fun makeName(s: String): SimpleName = SimpleName(s)

fun roundTrip(n: SimpleName): SimpleName = n

fun nameOf(n: PossiblyQualifiedName): String = n.value

fun isSimpleName(n: PossiblyQualifiedName): Boolean = n is SimpleName

fun makeHolder(): Holder = Holder(SimpleName("a"), null, listOf(SimpleName("b"), SimpleName("c")))

// excluded by the test build: not exported, so neither is anything that uses it
value class Hidden(override val value: String) : PossiblyQualifiedName

fun hiddenOf(s: String): Hidden = Hidden(s)
