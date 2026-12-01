package net.akehurst.kotlin.gradle.plugin.exportPublic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KotlinVersionCheckTest {

    @Test
    fun same_version_passes() {
        assertNull(KotlinVersionCheck.mismatchMessage("2.4.10", "2.4.10", "2.4.10"))
    }

    @Test
    fun built_for_the_catalogue_kotlin_version() {
        assertNull(KotlinVersionCheck.mismatchMessage(KotlinPluginInfo.KOTLIN_VERSION))
    }

    @Test
    fun other_patch_version_fails() {
        val message = assertNotNull(KotlinVersionCheck.mismatchMessage("2.4.20", "2.4.10", "2.4.10"))
        assertEquals(
            "exportPublic 2.4.10 works only with Kotlin 2.4.10, but this build uses Kotlin 2.4.20. " +
                    "exportPublic uses the Kotlin compiler's internal API, which changes between Kotlin versions. " +
                    "Use the exportPublic release built for Kotlin 2.4.20, if there is one (its version number is the Kotlin version), " +
                    "or use Kotlin 2.4.10.",
            message
        )
    }

    @Test
    fun pre_release_and_older_versions_fail() {
        for (used in listOf("2.4.10-RC", "2.5.0-Beta1", "2.4.0", "2.3.20")) {
            val message = assertNotNull(KotlinVersionCheck.mismatchMessage(used, "2.4.10", "2.4.10"), used)
            assertTrue(message.contains("uses Kotlin $used"), message)
        }
    }
}
