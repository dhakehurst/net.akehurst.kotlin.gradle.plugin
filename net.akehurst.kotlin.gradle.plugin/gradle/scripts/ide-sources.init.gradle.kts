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

// Used only when regenerating gradle/verification-metadata.xml (see README, Building).
// `./gradlew -I gradle/scripts/ide-sources.init.gradle.kts idea` downloads what an IDE downloads
// when it imports this build with sources: the sources of every dependency and, because the
// plug-ins use `java-gradle-plugin`, the sources of the Groovy jars bundled in Gradle, which Gradle
// fetches from its "Gradle Libs" repository together with their module metadata. CI never does this,
// so without this step the Groovy metadata is missing from the verification file and an IDE import
// fails verification. Sources and javadoc jars are trusted by a rule in the verification file; the
// metadata is recorded with checksums and keys. The IDE files go to ide-sources in the build directory, not into the
// working tree.
// IntelliJ IDEA also downloads the source zip of the Gradle version itself (gradle-<version>-src.zip)
// from services.gradle.org ("Gradle distributions"); `idea` resolves it the same way, so its SHA-256
// is recorded too. Gradle does not sign that zip, so the checksum is its only check.
rootProject {
    val gradleSources = buildscript.configurations.detachedConfiguration(
        buildscript.dependencies.create("gradle:gradle:${gradle.gradleVersion}:src@zip"),
    )
    buildscript.repositories.ivy {
        name = "Gradle distributions"
        url = uri("https://services.gradle.org")
        patternLayout { artifact("/distributions/[module]-[revision](-[classifier])(.[ext])") }
        metadataSources { artifact() }
        content { includeModule("gradle", "gradle") }
    }
    val ideGradleSources = tasks.register("ideGradleSources") {
        doLast { gradleSources.resolve() }
    }
    tasks.matching { it.name == "idea" }.configureEach { dependsOn(ideGradleSources) }
}

allprojects {
    apply(plugin = "idea")
    val ideDir = layout.buildDirectory.dir("ide-sources")
    extensions.configure<org.gradle.plugins.ide.idea.model.IdeaModel> {
        module {
            isDownloadSources = true
            isDownloadJavadoc = true
        }
    }
    tasks.withType<org.gradle.plugins.ide.idea.GenerateIdeaModule>().configureEach {
        outputFile = ideDir.get().file("${project.name}.iml").asFile
    }
    tasks.withType<org.gradle.plugins.ide.idea.GenerateIdeaProject>().configureEach {
        outputFile = ideDir.get().file("${project.name}.ipr").asFile
    }
    tasks.withType<org.gradle.plugins.ide.idea.GenerateIdeaWorkspace>().configureEach {
        outputFile = ideDir.get().file("${project.name}.iws").asFile
    }
}
