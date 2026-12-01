import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.ZoneId

// Lock the plug-in classpath of this build script too (buildscript-gradle.lockfile).
buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply true
    alias(libs.plugins.dokka) apply true
    alias(libs.plugins.buildconfig) apply true
    `java-gradle-plugin`
    `maven-publish`
    signing
    alias(libs.plugins.plugin.publish)
}

val kotlin_languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val kotlin_apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val jvmTargetVersion = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}
buildConfig {
    val now = Instant.now()
    fun fBbuildStamp(): String = DateTimeFormatter.ISO_DATE_TIME.withZone(ZoneId.of("UTC")).format(now)
    fun fBuildDate(): String = DateTimeFormatter.ofPattern("yyyy-MMM-dd").withZone(ZoneId.of("UTC")).format(now)
    fun fBuildTime(): String = DateTimeFormatter.ofPattern("HH:mm:ss z").withZone(ZoneId.of("UTC")).format(now)

    buildConfigField("String", "version", "\"${project.version}\"")
    buildConfigField("String", "buildStamp", "\"${fBbuildStamp()}\"")
    buildConfigField("String", "buildDate", "\"${fBuildDate()}\"")
    buildConfigField("String", "buildTime", "\"${fBuildTime()}\"")
}

dependencies {
    // compileOnly: the build that applies jsIntegration already has the Kotlin Gradle plugin; use its version, do not ship ours
    compileOnly(kotlin("gradle-plugin-api"))
    compileOnly(libs.kotlin.gradle.plugin)
    implementation(libs.kotlinx.serialization.json)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions>>().configureEach {
    compilerOptions {
        languageVersion.set(kotlin_languageVersion)
        apiVersion.set(kotlin_apiVersion)
        jvmTarget.set(jvmTargetVersion)
        //freeCompilerArgs.add("-opt-in=org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
    }
}

gradlePlugin {
    website.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    vcsUrl.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
    plugins {
        create(project.name) {
            id = "${project.group}.${project.name}"
            implementationClass = "${project.group}.${project.name}.JsIntegrationGradlePlugin"
            displayName = project.name
            description = "Gradle plugin enable use of Kotlin's node/yarn infrastructure for building "
            tags.set(listOf("kotlin", "javascript", "typescript", "kotlin-js", "kotlin-multiplatform", "node", "yarn"))
        }
    }
}

fun getProjectProperty(s: String) = project.findProperty(s) as String?
// SONATYPE_PASSWORD is used as the signing passphrase. It is not required when the build is configured,
// so `build` runs without any credentials (for example in CI).
val sonatype_pwd = getProjectProperty("SONATYPE_PASSWORD")
if (sonatype_pwd != null) project.ext.set("signing.password", sonatype_pwd)

configure<PublishingExtension> {
    repositories {
//        maven {
//            name = "Other"
//            setUrl(getProjectProperty("PUB_URL") ?: "<use -P PUB_URL=<...> to set>")
//            credentials {
//                username = getProjectProperty("PUB_USERNAME")
//                    ?: error("Must set project property with Username (-P PUB_USERNAME=<...> or set in ~/.gradle/gradle.properties)")
//                password = getProjectProperty("PUB_PASSWORD") ?: error("Must set project property with Sonatype Password (-P PUB_PASSWORD=<...> or set in ~/.gradle/gradle.properties)")
//            }
//        }
    }
    publications.withType<MavenPublication> {
        pom {
            name.set("jsIntegration")
            description.set("Gradle plugin to use Kotlin's node/yarn infrastructure for building")
            url.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")

            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    name.set("Dr. David H. Akehurst")
                    email.set("dr.david.h@akehurst.net")
                }
            }
            scm {
                url.set("https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin")
            }
        }
    }
}

configure<SigningExtension> {
    useGpgCmd()
    val publishing = project.properties["publishing"] as PublishingExtension
    sign(publishing.publications)
}

tasks.named {
    it=="publishJsIntegrationPluginMarkerMavenPublicationToSonatypeRepository"
}.configureEach {
    dependsOn("signPluginMavenPublication", "signJsIntegrationPluginMarkerMavenPublication")
}
tasks.named {
    it=="publishPluginMavenPublicationToSonatypeRepository"
}.configureEach {
    dependsOn( "signJsIntegrationPluginMarkerMavenPublication")
}