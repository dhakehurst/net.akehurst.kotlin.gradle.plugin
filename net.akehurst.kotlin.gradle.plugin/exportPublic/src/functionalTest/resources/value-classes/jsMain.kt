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

sealed interface Named {
    val value: String
}

interface Marker

value class Label(override val value: String) : Named, Marker {
    val length: Int get() = value.length

    // not exportable without @JsName: not exported, with a warning
    constructor(i: Int) : this(i.toString())

    companion object {
        // not exportable: not exported, with a warning
        val Label.shout: String get() = value.uppercase()

        fun of(s: String): Label = Label(s)
    }
}

class Holder(val name: Label, val nameN: Label?, val names: List<Label>) {
    val asNamed: Named get() = name

    fun withName(n: Label): Holder = Holder(n, nameN, names)

    // use a value class that is not exported: not exported, with a warning, but Holder is
    val hidden: Hidden get() = Hidden(name.value)

    fun hiddenName(h: Hidden): String = h.value
}

fun makeName(s: String): Label = Label(s)

fun roundTrip(n: Label): Label = n

fun nameOf(n: Named): String = n.value

fun isLabel(n: Named): Boolean = n is Label

fun makeHolder(): Holder = Holder(Label("a"), null, listOf(Label("b"), Label("c")))

// excluded by the test build: not exported, so neither is anything that uses it
value class Hidden(override val value: String) : Named

fun hiddenOf(s: String): Hidden = Hidden(s)
