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
    // SBOM (DEP-09). Applied to the root, it registers cyclonedxDirectBom in every project.
    alias(libs.plugins.cyclonedx)
    alias(libs.plugins.detekt) apply false
}

// The SBOM timestamp is the time of the commit built from, never the clock of the machine that built
// it, so that rebuilding a commit gives byte-identical SBOMs (KMP-11). Where and when a release was
// built is recorded by its build provenance attestation.
fun git(vararg args: String): String = try {
    providers.exec {
        commandLine("git", *args)
        environment("TZ", "UTC")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} catch (e: Exception) {
    "" // no git, for example a build from a source archive
}
val gitCommitTime = git("log", "-1", "--format=%cd", "--date=format-local:%Y-%m-%dT%H:%M:%SZ").ifEmpty { "unknown" }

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
    // Static analysis (KMP-14): detekt runs as part of `check`, with the committed configuration
    // config/detekt/detekt.yml on top of detekt's defaults. Findings that were there when detekt was
    // added are in each project's detekt-baseline.xml; any new finding fails the build. To accept a
    // finding on purpose, suppress it in the code with a comment saying why, rather than adding it to
    // the baseline. `./gradlew detektBaseline` rewrites the baselines.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        apply(plugin = "dev.detekt")
        configure<dev.detekt.gradle.extensions.DetektExtension> {
            buildUponDefaultConfig.set(true)
            config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
            baseline.set(layout.projectDirectory.file("detekt-baseline.xml"))
            parallel.set(true)
        }
        dependencies {
            // Formatting rules (ktlint) and this build's own rules (detekt-rules).
            "detektPlugins"(rootProject.libs.detekt.ktlint)
            if (project.name != "detekt-rules") "detektPlugins"(project(":detekt-rules"))
        }
        // Generated sources (BuildConfig) are not analysed.
        tasks.withType<dev.detekt.gradle.Detekt>().configureEach { exclude { it.file.startsWith(layout.buildDirectory.get().asFile) } }
    }

}

// The plug-ins: everything below is for the published projects, not for detekt-rules.
configure(subprojects.filter { it.name != "detekt-rules" }) {

    apply(plugin = "maven-publish")

    // One CycloneDX SBOM per plug-in, published with each release as a GitHub release asset (the
    // Plugin Portal does not take it). It lists what the plug-in brings into a user's build: its
    // runtime classpath. compileOnly dependencies (the Kotlin Gradle plug-in) come from the user's build.
    tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
        includeConfigs = listOf("runtimeClasspath")
        failOnUnresolvedDependencies = true
        xmlOutput.unsetConvention()
        jsonOutput = layout.buildDirectory.file("reports/sbom/${project.name}-${project.version}-cyclonedx.json")
        // Manufacturer (creator) of the plug-in, as metadata.manufacturer (DEP-09). Plug-in 3.6.1 has no
        // setting for suppliers: they are added below.
        organizationalEntity = org.cyclonedx.model.OrganizationalEntity().apply {
            name = "Dr. David H. Akehurst"
            urls = listOf("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
        }
        // Reproducible SBOM (KMP-11): no random serial number, no CI run reference, and the commit time
        // in place of the time the SBOM was written. The release attestation records the CI run.
        includeBomSerialNumber = false
        includeBuildSystem = false
        // Supplier of every component (DEP-09, A1 KMP-08). The plug-in leaves it empty. It is taken from the
        // <organization> of the component's POM (or of its parent POMs, as Maven inherits it). Most POMs name
        // none: then, and for this build's own modules, it comes from gradle/sbom-suppliers.properties, by
        // Maven group. The supplier of the plug-in itself is also set as metadata.supplier. A component with
        // neither fails the build, so that no SBOM is published with a supplier missing.
        val supplierFile = rootProject.layout.projectDirectory.file("gradle/sbom-suppliers.properties")
        inputs.file(supplierFile).withPropertyName("sbomSuppliers")
        doLast {
            val entries = java.util.Properties().apply { supplierFile.asFile.reader(Charsets.UTF_8).use { load(it) } }
            val suppliers = entries.stringPropertyNames().associateWith { key ->
                val parts = entries.getProperty(key).split("|")
                check(2 == parts.size) { "Supplier of '$key' in ${supplierFile.asFile} is not '<name>|<URL>'" }
                org.cyclonedx.model.OrganizationalEntity().apply { name = parts[0].trim(); urls = listOf(parts[1].trim()) }
            }
            fun supplierOf(group: String?): org.cyclonedx.model.OrganizationalEntity {
                val key = suppliers.keys.filter { group == it || group?.startsWith("$it.") == true }.maxByOrNull { it.length }
                return checkNotNull(key?.let { suppliers[it] }) {
                    "No supplier for Maven group '$group', neither in its POM nor in ${supplierFile.asFile}: add one there"
                }
            }
            // The <organization> of a POM, or of its parent POMs. The POMs are resolved from the same repositories,
            // with the same dependency verification, as the dependencies themselves.
            val pomOrganizations = mutableMapOf<String, org.cyclonedx.model.OrganizationalEntity?>()
            fun pomOrganization(group: String, name: String, version: String): org.cyclonedx.model.OrganizationalEntity? =
                pomOrganizations.getOrPut("$group:$name:$version") {
                    val pom = configurations.detachedConfiguration(dependencies.create("$group:$name:$version@pom"))
                        .apply { isTransitive = false }.resolve().single()
                    val project = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
                        .newDocumentBuilder().parse(pom).documentElement
                    fun org.w3c.dom.Element.child(tag: String) =
                        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>()
                            .firstOrNull { tag == it.tagName }
                    val organization = project.child("organization")
                    val orgName = organization?.child("name")?.textContent?.trim().orEmpty()
                    if (orgName.isNotEmpty()) {
                        org.cyclonedx.model.OrganizationalEntity().apply {
                            this.name = orgName
                            urls = listOfNotNull(organization?.child("url")?.textContent?.trim()?.takeIf { it.isNotEmpty() })
                        }
                    } else {
                        project.child("parent")?.let { parent ->
                            val parentGroup = parent.child("groupId")?.textContent?.trim()
                            val parentName = parent.child("artifactId")?.textContent?.trim()
                            val parentVersion = parent.child("version")?.textContent?.trim()
                            if (null == parentGroup || null == parentName || null == parentVersion) null
                            else pomOrganization(parentGroup, parentName, parentVersion)
                        }
                    }
                }
            fun supplierOf(component: org.cyclonedx.model.Component): org.cyclonedx.model.OrganizationalEntity =
                // this build's own modules are project dependencies: they have no POM to read yet
                if (component.purl.contains("project_path=")) supplierOf(component.group)
                else pomOrganization(component.group, component.name, component.version) ?: supplierOf(component.group)
            val json = jsonOutput.get().asFile
            val bom = org.cyclonedx.parsers.JsonParser().parse(json)
            bom.metadata.supplier = supplierOf(bom.metadata.component.group)
            bom.metadata.component.supplier = bom.metadata.supplier
            bom.components.orEmpty().forEach { it.supplier = supplierOf(it) }
            val schema = schemaVersion.get() // the version the plug-in wrote
            json.writeText(org.cyclonedx.generators.BomGeneratorFactory.createJson(schema, bom).toJsonString())
        }
        val sbomTime = gitCommitTime
        if (sbomTime != "unknown") doLast {
            // Fails if the plug-in's output format changes, rather than silently losing reproducibility.
            val file = jsonOutput.get().asFile
            val text = file.readText()
            val regex = Regex(""""timestamp"\s*:\s*"[^"]*"""")
            check(regex.containsMatchIn(text)) { "No SBOM timestamp found in $file" }
            file.writeText(text.replaceFirst(regex, "\"timestamp\" : \"$sbomTime\""))
        }
    }

    // Signing (BLD-06, KMP-21). Releases are signed in CI with an in-memory key from the 'release'
    // environment's secrets, passed as the Gradle properties signingInMemoryKey and
    // signingInMemoryKeyPassword (environment variables ORG_GRADLE_PROJECT_...). Without a key,
    // nothing is signed, so local builds and publishToMavenLocal need no key; publishing to the
    // Plugin Portal without one fails.
    pluginManager.withPlugin("signing") {
        val signingKey = findProperty("signingInMemoryKey") as String?
        val signingPassword = findProperty("signingInMemoryKeyPassword") as String?
        configure<SigningExtension> {
            // com.gradle.plugin-publish adds its own signing tasks; without a key they are skipped.
            isRequired = signingKey != null
            if (signingKey != null) {
                useInMemoryPgpKeys(signingKey, signingPassword)
                sign(the<PublishingExtension>().publications)
            }
        }
        // Each publish task may read the signatures of the other publications (the plug-in marker
        // publication), so it runs after all signing tasks.
        tasks.withType<AbstractPublishToMaven>().configureEach { dependsOn(tasks.withType<Sign>()) }
        tasks.named { it == "publishPlugins" }.configureEach {
            val hasKey = signingKey != null
            doFirst { require(hasKey) { "Releases must be signed: set signingInMemoryKey" } }
        }
    }

    // The Kotlin Gradle plug-in's optional PGP helper tasks use Bouncy Castle: raise it to a version without
    // known vulnerabilities (DEP-05; see `bouncycastle` in the version catalogue). The configuration is not published.
    configurations.named { "kotlinBouncyCastleConfiguration" == it }.configureEach {
        listOf(
            rootProject.libs.bouncycastle.bcpg,
            rootProject.libs.bouncycastle.bcpkix,
            rootProject.libs.bouncycastle.bcprov,
            rootProject.libs.bouncycastle.bcutil,
        ).forEach { dependencyConstraints.add(project.dependencies.constraints.create(it.get())) }
    }

    // Functional tests (KMP-13): src/functionalTest runs real builds with Gradle TestKit, once with the
    // lowest and once with the highest supported Gradle version (gradle-lowest, gradle-highest in the
    // version catalogue). Each test build applies the plug-in as a user would, by id and version, from a
    // repository in this build's output that the plug-in is published to first; the Kotlin Gradle plug-in
    // and other dependencies of the test builds come from the Plugin Portal and Maven Central. The Gradle
    // distributions are resolved here, so they are locked and verified, and each test build verifies its own
    // downloads with a copy of gradle/verification-metadata.xml (DEP-02). Part of `check`.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        val functionalTestRepo = layout.buildDirectory.dir("functional-test-repo")
        the<PublishingExtension>().repositories.maven {
            name = "functionalTest"
            url = uri(functionalTestRepo)
        }
        // Emptied before each publish, so only the current SNAPSHOT is in it.
        val cleanFunctionalTestRepo = tasks.register<Delete>("cleanFunctionalTestRepo") { delete(functionalTestRepo) }
        tasks.withType<PublishToMavenRepository>().matching { it.name.endsWith("ToFunctionalTestRepository") }.configureEach {
            dependsOn(cleanFunctionalTestRepo)
        }
        val functionalTest = the<SourceSetContainer>().create("functionalTest")
        dependencies {
            "functionalTestImplementation"(kotlin("test-junit5"))
            "functionalTestImplementation"(gradleTestKit())
        }
        val verificationDir = rootProject.layout.projectDirectory.dir("gradle")
        // Set -PfunctionalTest.writeVerificationMetadata=sha256 (or sha256,pgp) to let the test builds add the
        // entries they need to gradle/verification-metadata.xml (README, Building).
        val writeVerificationMetadata = providers.gradleProperty("functionalTest.writeVerificationMetadata")
        val gradleVersions = mapOf(
            "LowestGradle" to rootProject.libs.versions.gradle.lowest.get(),
            "HighestGradle" to rootProject.libs.versions.gradle.highest.get(),
        )
        val functionalTestTasks = gradleVersions.map { (label, gradleVersion) ->
            val distribution = configurations.create("functionalTest${label}Distribution") {
                isCanBeConsumed = false
                isTransitive = false
            }
            dependencies { distribution("gradle:gradle:$gradleVersion@zip") }
            tasks.register<Test>("functionalTest$label") {
                description = "Runs builds that apply the plug-in, with Gradle TestKit and Gradle $gradleVersion."
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                testClassesDirs = functionalTest.output.classesDirs
                classpath = functionalTest.runtimeClasspath
                useJUnitPlatform()
                dependsOn("publishAllPublicationsToFunctionalTestRepository")
                // The jars, not the repository: each SNAPSHOT publish gets a new timestamp, but the jars
                // are reproducible, so the tests run again only when the plug-in changes.
                inputs.files(tasks.named("jar")).withPropertyName("pluginJar")
                inputs.files(tasks.withType<GenerateMavenPom>(), tasks.withType<GenerateModuleMetadata>()).withPropertyName("pluginMetadata")
                inputs.files(distribution).withPropertyName("gradleDistribution")
                inputs.files(verificationDir.file("verification-metadata.xml"), verificationDir.file("verification-keyring.keys"))
                    .withPropertyName("verification")
                // A separate TestKit directory per Gradle version, so that the two tasks can run at the same time.
                val testKitDir = layout.buildDirectory.dir("tmp/functionalTest$label/testkit").get().asFile.absolutePath
                val distributionFiles: FileCollection = distribution
                doFirst { systemProperty("functionalTest.gradleDistribution", distributionFiles.singleFile.absolutePath) }
                systemProperty("functionalTest.testKitDir", testKitDir)
                systemProperty("functionalTest.repo", functionalTestRepo.get().asFile.absolutePath)
                systemProperty("functionalTest.pluginVersion", project.version.toString())
                systemProperty("functionalTest.kotlinVersion", rootProject.libs.versions.kotlin.get())
                systemProperty("functionalTest.verificationDir", verificationDir.asFile.absolutePath)
                if (writeVerificationMetadata.isPresent) {
                    systemProperty("functionalTest.writeVerificationMetadata", writeVerificationMetadata.get())
                    outputs.upToDateWhen { false }
                }
                shouldRunAfter(tasks.named("test"))
            }
        }
        val functionalTestTask = tasks.register("functionalTest") {
            description = "Runs the functional tests with the lowest and the highest supported Gradle version."
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            dependsOn(functionalTestTasks)
        }
        tasks.named("check") { dependsOn(functionalTestTask) }
    }

    // Reproducible archives (KMP-11): no file timestamps, fixed file order.
    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }

    // Every jar (classes, sources, javadoc) carries the licence and notice files (DEP-08).
    tasks.withType<Jar>().configureEach {
        from(rootProject.layout.projectDirectory.dir("..")) {
            include("LICENSE.txt", "NOTICE.txt")
            into("META-INF")
        }
    }

}
