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

## What the plug-ins do to your build

Gradle plug-ins run inside your build with its full permissions. This section lists everything these
two do, so you can judge that before applying them.

### exportPublic

- Adds the extension `exportPublic` (`exportPatterns`).
- Adds its compiler plug-in to the `main` compilation of each Kotlin/JS target only. The Kotlin Gradle
  plug-in resolves the compiler plug-in jar (`net.akehurst.kotlin.gradle.plugin:exportPublic`) from your
  project's dependency repositories, which is why `gradlePluginPortal()` must be listed there.
- During compilation it marks public declarations that match `exportPatterns` (all, by default) as
  exported to JavaScript, as if they had `@JsExport`. It changes only the compiled JS output.
- It starts no processes, makes no network connections, reads no environment variables and writes no
  files of its own. It collects no telemetry.

### jsIntegration

jsIntegration lets a build run yarn on a Node.js project that uses the Kotlin/JS output, using the
Node.js and yarn that the Kotlin Gradle plug-in installs.

When applied, it:

- applies Gradle's `base` plug-in, adds the extension `jsIntegration`, and creates a dependency
  configuration (`nodeModule` by default, set by `nodeModuleConfigurationName`) for Kotlin/JS modules;
- after all projects are evaluated, creates the output directories `nodeOutDirectoryDev` and
  `nodeOutDirectoryProd` (default `build/node`), and registers the tasks below. If a source and an output
  directory are not both set, it logs an error and registers no tasks for that mode.

Tasks, all in the group `nodejs`, for each mode (`Dev`/`Development` with `nodeSrcDirectoryDev`,
`Prod`/`Production` with `nodeSrcDirectoryProd`):

| Task | Runs | Depends on |
|---|---|---|
| `yarnInstallAllDev`, `yarnInstallAllProd` | `yarn install` in the Node.js source directory | the Kotlin yarn set-up, the `nodeModule` configuration, the Kotlin/JS library compilation |
| `<name>_jsIntegrationBuildDevelopment`, `<name>_jsIntegrationBuildProduction` | `yarn <command>` in the Node.js source directory, one task for each entry `name to "command"` in `developmentCommand` / `productionCommand` (the command is split at spaces) | `:kotlinNodeJsSetup` and the matching `yarnInstallAll…` task |

The tasks run only when you run them (or a task that depends on them). When they run:

- **Processes:** yarn (from the Kotlin Gradle plug-in's yarn set-up) runs as a child process of Gradle,
  with Gradle's environment. `yarn install` runs the install scripts of the npm packages it installs, so
  their code runs with your permissions. Your own commands run whatever your `package.json` scripts say.
- **Network:** `yarn install` downloads the packages listed in the Node.js project's `package.json` and
  `yarn.lock` from the npm registry configured for yarn (the public registry unless `.npmrc`/`.yarnrc`
  say otherwise).
- **Files:** yarn writes `node_modules/` and updates `yarn.lock` in the Node.js **source** directory,
  outside the build directory. Commit `yarn.lock` and review its changes.
- The plug-in itself makes no network connections and collects no telemetry.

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
