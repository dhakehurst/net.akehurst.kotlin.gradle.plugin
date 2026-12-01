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
