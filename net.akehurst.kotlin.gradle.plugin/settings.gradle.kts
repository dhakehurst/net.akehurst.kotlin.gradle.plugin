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
import org.gradle.internal.jvm.Jvm

println("===============================================")
println("Gradle: ${GradleVersion.current()}")
println("JVM: ${Jvm.current()} '${Jvm.current().javaHome}'")
println("===============================================")

// Repositories are declared only here (Secure Development Requirements, DEP-01 / KMP-03).
// Build scripts may not add their own: the build fails if one does.
pluginManagement {
    repositories {
        // Maven Central first: most plug-ins used here (Kotlin, Dokka, buildconfig) are published
        // there, and the Plugin Portal's copies of their marker POMs differ from Central's, which
        // would not match the checksums in gradle/verification-metadata.xml.
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        // Gradle distributions for the functional tests (KMP-13), resolved as gradle:gradle:<version>@zip so
        // that they are locked and verified like other dependencies (DEP-02). Only the group "gradle" comes
        // from here, and nothing else does.
        exclusiveContent {
            forRepository {
                ivy {
                    name = "Gradle distributions"
                    url = uri("https://services.gradle.org/distributions")
                    patternLayout { artifact("[module]-[revision]-bin.[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup("gradle") }
        }
    }
}

rootProject.name = file(".").name

fileTree(".") {
    include ("**/build.gradle")
    include ("**/build.gradle.kts")
    exclude ("build.gradle") // Exclude the root _build file.
    exclude ("build.gradle.kts") // Exclude the root _build file.
    exclude (".gradle-build/**") // build output, including the Gradle homes of the functional test builds
    exclude (".gradle/**")
}.forEach {
    val prj = it.parentFile.name
    println( "including $prj at "+relativePath(it.parent))
    include(prj)
    project(":$prj").projectDir = File(relativePath(it.parent))
}
