[![Gradle Plugin Portal](https://img.shields.io/maven-metadata/v/https/plugins.gradle.org/m2/net/akehurst/kotlin/gradle/plugin/exportPublic/maven-metadata.xml.svg?colorB=007ec6&label=gradle%20plugin)](https://plugins.gradle.org/plugin/net.akehurst.kotlin.gradle.plugin.exportPublic)
![Kotlin Version](https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fraw.githubusercontent.com%2Fdhakehurst%2Fnet.akehurst.kotlin.compose%2Frefs%2Fheads%2Fmain%2Fnet.akehurst.kotlin.compose%2Fgradle%2Flibs.versions.toml&search=kotlin%20%3D%20%22(%5B%5E%22%5D%2B)%22&replace=%241&label=Kotlin&color=green&link=https%3A%2F%2Fkotlinlang.org%2F)

# net.akehurst.kotlin.gradle.plugin
- exportPublic
- jsIntegration


Latest Kotlin uses DCE to minimise JS module code size.
Their suggestion is to add @JsExport annotation to all classes that you want to export.
I don't like this. I think anything marked with public visibility should be exported.
This plugin make that happen.


## Add the plugin

```
plugins {
    id("net.akehurst.kotlin.gradle.plugin.exportPublic") version("<latest version>")
}
```

### Kotlin version

Use the exportPublic version that matches your Kotlin version: exportPublic 2.4.10 is for Kotlin 2.4.10.
exportPublic changes the compiler's intermediate code through the Kotlin compiler's internal API,
which changes between Kotlin versions, so each release is built against exactly one Kotlin version.

- If your build uses a newer Kotlin, exportPublic fails your build with a message that names both versions.
- If your build uses an older Kotlin, Gradle raises your Kotlin Gradle plug-in to exportPublic's Kotlin
  version, because exportPublic depends on that version of the Kotlin Gradle plug-in API.

By default it exports all public declarations.
To limit this add some configuration

```
exportPublic {
    exportPatterns.set(
        listOf(
            "<qualified name glob>",
            "some.package.name.**"
        )
    )
}
```

This is a kotlin compiler plugin, published as a gradle-plugin, thus the gradlePluginPortal
must be added as a repository in order for dependencies to be resolved.

```
repositories {
    mavenCentral()
    gradlePluginPortal()
    ...
}
```

## Security, defects and contributions

- Security vulnerabilities: report privately, see [SECURITY.md](SECURITY.md).
- Defects and questions: use the [issue tracker](https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin/issues).
- Public contributions are not accepted at the moment, see [CONTRIBUTING.md](CONTRIBUTING.md).

## Building

The Gradle build is in `net.akehurst.kotlin.gradle.plugin/` and needs JDK 17.

Dependencies are pinned and verified:

- Versions are in `gradle/libs.versions.toml`.
- The exact resolved versions, including transitive ones, are in the committed `*gradle.lockfile` files.
- The SHA-256 checksum of every downloaded artefact, and the PGP key of each publisher that signs, are in
  `gradle/verification-metadata.xml` and `gradle/verification-keyring.keys`. The build fails if an
  artefact does not match.

After changing a version in the catalogue, update the lock files and the verification data in the same change:

```
./gradlew --refresh-dependencies --write-verification-metadata sha256 resolveAndLockAll --write-locks build publishToMavenLocal dokkaGenerate cyclonedxBom
./gradlew --write-verification-metadata sha256,pgp --export-keys build publishToMavenLocal dokkaGenerate cyclonedxBom
python3 gradle/scripts/pin-trusted-keys.py
```

The last step narrows each trusted PGP key to the exact component versions in the file. Without it,
Gradle trusts a key for a whole group, and a new version from that group would be accepted without a
recorded checksum.

Check the diff of both files before committing. Never update them only to make an unexplained
verification failure go away. Gradle also creates `gradle/verification-keyring.gpg`; it is ignored, and only the `.keys` file
is committed. The build never contacts a key server (`key-servers enabled="false"`).

`publishToMavenLocal` needs no signing key: artefacts are signed only when a key is given.

## Releasing

Releases are published to the Gradle Plugin Portal only, from GitHub Actions, never from a personal
computer. The owner starts the `Release` workflow by hand on `main` with the version (for example `2.4.10`),
and approves the deployment to the `release` environment, which holds the signing key and the Plugin
Portal key. The workflow builds and tests, signs every artefact with the CI key, publishes, then creates
the tag `v<version>` and a GitHub release with a CycloneDX SBOM for each plug-in, the plug-in jars and
their SHA-256 checksums. A version that already has a tag is refused.

Each release has a signed build provenance attestation for its jars and SBOMs, issued by GitHub for
the release workflow run. Check a jar with
`gh attestation verify <jar> --repo dhakehurst/net.akehurst.kotlin.gradle.plugin`.

The jars are reproducible: they contain the version, git commit and commit time, but no build time,
host or file timestamps, so two builds of the same commit with the same JDK (Temurin 17) give
byte-identical jars. CI checks this on every change (two builds on the same runner).

The jars, SBOMs and checksums attached to the GitHub release come from the same Gradle run that
uploads to the Plugin Portal. The version must match `project` in `gradle/libs.versions.toml`
(with or without `-SNAPSHOT`).

Owner set-up of the `release` environment: required reviewer (the owner), deployment branches limited to
`main`, and the secrets `SIGNING_KEY`, `SIGNING_KEY_PASSWORD`, `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

If a release fails part-way: before `publishPlugins` uploads, nothing is published and the workflow can be
run again. If the Plugin Portal already has the version (it never replaces one) but the GitHub release is
missing, create it by hand from the run's commit with the assets saved on the run
(`gh release create v<version> <assets> --target <commit>`); if only one plug-in was uploaded, bump `project`
in `gradle/libs.versions.toml` on `main` (through the usual pull request) and release the next patch version.

The CI job "Release dry run" runs the same build on every change, signing with a throwaway key and
publishing only to the runner's Maven local.
