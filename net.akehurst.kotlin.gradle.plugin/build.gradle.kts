/**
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


// Lock the plug-in classpath of this build script too (buildscript-gradle.lockfile).
buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.buildconfig) apply false
    alias(libs.plugins.kotlin.kapt) apply false
}


allprojects {
    fun getProjectProperty(s: String) = project.findProperty(s) as String?

    // Every resolved configuration is locked; the lock files (gradle.lockfile) are committed, so
    // the exact versions, including transitive ones, are in the repository and can be scanned
    // (DEP-02, DEP-05 / KMP-05). After changing a version in gradle/libs.versions.toml, run
    // `./gradlew resolveAndLockAll --write-locks` and commit the changed lock files.
    dependencyLocking {
        lockAllConfigurations()
        // A configuration with no lock state fails instead of resolving unlocked.
        lockMode.set(LockMode.STRICT)
    }
    tasks.register("resolveAndLockAll") {
        description = "Resolves every resolvable configuration, so that --write-locks updates all lock files."
        notCompatibleWithConfigurationCache("Resolves configurations at execution time")
        doFirst {
            require(gradle.startParameter.isWriteDependencyLocks) { "Run with --write-locks" }
        }
        doLast {
            configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
        }
    }

    group = rootProject.name
    version = getProjectProperty("PUB_VERSION") ?: rootProject.libs.versions.project.get()

    project.layout.buildDirectory = File(rootProject.projectDir, ".gradle-build/${project.name}")
}


subprojects {

    apply(plugin = "maven-publish")

    // Every jar (classes, sources, javadoc) carries the licence and notice files (DEP-08).
    tasks.withType<Jar>().configureEach {
        from(rootProject.layout.projectDirectory.dir("..")) {
            include("LICENSE.txt", "NOTICE.txt")
            into("META-INF")
        }
    }

}