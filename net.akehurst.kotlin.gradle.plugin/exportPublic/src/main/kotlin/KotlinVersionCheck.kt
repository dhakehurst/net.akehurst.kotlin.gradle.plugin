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

/**
 * exportPublic changes the Kotlin compiler's IR, through an internal compiler API that changes
 * between Kotlin releases. Each exportPublic release is built against exactly one Kotlin version
 * and only works with that version, so the user's build fails early on any other version.
 */
internal object KotlinVersionCheck {

    /** Returns null when [usedKotlinVersion] is the Kotlin version exportPublic was built for, else the reason to fail. */
    fun mismatchMessage(
        usedKotlinVersion: String,
        supportedKotlinVersion: String = KotlinPluginInfo.KOTLIN_VERSION,
        exportPublicVersion: String = KotlinPluginInfo.PROJECT_VERSION,
    ): String? = when (usedKotlinVersion) {
        supportedKotlinVersion -> null
        else -> "exportPublic $exportPublicVersion works only with Kotlin $supportedKotlinVersion, but this build uses Kotlin $usedKotlinVersion. " +
                "exportPublic uses the Kotlin compiler's internal API, which changes between Kotlin versions. " +
                "Use the exportPublic release built for Kotlin $usedKotlinVersion, if there is one (its version number is the Kotlin version), " +
                "or use Kotlin $supportedKotlinVersion."
    }
}
