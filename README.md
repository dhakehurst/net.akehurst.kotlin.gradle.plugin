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

Use the exportPublic version that matches your Kotlin version: each exportPublic release has the version number
of the Kotlin version it is for.
exportPublic changes the compiler's intermediate code through the Kotlin compiler's internal API,
which changes between Kotlin versions, so each release is built against exactly one Kotlin version.

- If your build uses a newer Kotlin, exportPublic fails your build with a message that names both versions.
- If your build uses an older Kotlin, what happens depends on where the plug-ins are declared. When both are
  resolved together, for example in the same `plugins {}` block, Gradle raises your Kotlin Gradle plug-in to
  exportPublic's Kotlin version, because exportPublic depends on that version of the Kotlin Gradle plug-in API.
  When Kotlin is resolved first, for example declared in the root project with `apply false` and exportPublic
  applied in a subproject, exportPublic fails your build with the same message.

### Supported versions

| Plug-in | Kotlin | Gradle |
|---------|--------|--------|
| exportPublic | the release's own version only (2.4.10 for release 2.4.10) | 8.14.4 to 9.9.3 |
| jsIntegration | the release's own version (2.4.10 for release 2.4.10) | 8.14.4 to 9.9.3 |

Both plug-ins need Java 17 or newer. The functional tests apply each plug-in in real builds with the lowest and the
highest supported Gradle version, with that Kotlin version. Older Gradle versions do not work: the plug-ins are
built against the Gradle 9.5 API. Newer Gradle versions are not tested.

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

A glob matches qualified names, with `.` as separator: `*` matches within one name segment, `?` one character,
`**` as a whole segment any number of segments (so `a.**.b` also matches `a.b`), `[...]` / `[!...]` one
character from (or not from) a set, `{x,y}` either alternative, and `\` makes the next character literal.
The same matcher is used by `toRegexFromGlob` in kotlinx-utils.

Some public declarations cannot be exported to JavaScript, for example an `inline` function, a class with
overloaded methods, or one whose constructor takes a function type. exportPublic skips each of them with a
compiler warning that names it and says how to resolve it. With warnings as errors
(`allWarningsAsErrors`) such a warning fails the build. Either change the code so that it can be exported (for
example, give overloaded functions distinct names, or use `@JsName`), or exclude the declaration, which then gets
only an info message:

```
exportPublic {
    excludePatterns.set(
        listOf(
            "some.package.name.Overloads", // has overloaded methods
            "some.package.name.internal.**"
        )
    )
}
```

`excludePatterns` uses the same globs, and wins over `exportPatterns`. It only stops exportPublic adding the
export: a declaration that has `@JsExport` in its source is still exported. A pattern for a class does not cover its
nested classes; use `some.package.name.Overloads.**` as well for those.

Members of an exported class that `@JsExport` in source would reject, a secondary constructor without `@JsName`
and an extension property, are left out of the export (exportPublic marks them `@JsExport.Ignore`), each with a
warning. Their patterns are `<class>.<init>` (all secondary constructors of the class) and `<class>.<property>`.

Value classes are exported like other classes, so JavaScript gets objects of the class (for example
`obj.name.value`), not the underlying value, and can pass them back. A value class that is not exported (for
example, one that is excluded) in the module being compiled makes every declaration that uses it in its type not exportable either, so the
generated TypeScript never declares a type that JavaScript does not get: a top-level function or property is skipped,
and a property or method of an exported class is left out (`@JsExport.Ignore`), each with a warning. A class whose
constructor takes such a value class is not exported. A value class that wraps `Long` can be
exported only with the compiler argument `-Xes-long-as-bigint` (in each module that links it); without it,
exportPublic reports a compiler error, unless the class is excluded. On Kotlin/Wasm, exportPublic does nothing.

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

- Adds the extension `exportPublic` (`exportPatterns`, `excludePatterns`).
- Adds its compiler plug-in to the `main` compilation of each Kotlin/JS target only. The Kotlin Gradle
  plug-in resolves the compiler plug-in jar (`net.akehurst.kotlin.gradle.plugin:exportPublic`) from your
  project's dependency repositories, which is why `gradlePluginPortal()` must be listed there.
- During compilation it marks public declarations that match `exportPatterns` (all, by default) and not
  `excludePatterns` as exported to JavaScript, as if they had `@JsExport`, including value classes. Members of
  those classes that cannot be exported (secondary constructors without `@JsName`, extension properties) are
  marked `@JsExport.Ignore`, with a warning. It changes only the compiled JS output. It reports a compiler error for
  a value class that wraps `Long` when `-Xes-long-as-bigint` is not set.
- It starts no processes, makes no network connections, reads no environment variables and writes no
  files of its own; it only reports messages in the compiler output. It collects no telemetry.

### jsIntegration

jsIntegration lets a build run yarn on a Node.js project that uses the Kotlin/JS output, with the yarn
that the Kotlin Gradle plug-in downloads.

When applied, it:

- applies Gradle's `base` plug-in, adds the extension `jsIntegration`, and creates a dependency
  configuration (`nodeModule` by default, set by `nodeModuleConfigurationName`) for Kotlin/JS modules;
- after all projects are evaluated, applies the Kotlin Gradle plug-in's yarn and Node.js set-up to the
  **root project**, if it is not already applied, to find the yarn it runs;
- for each mode whose source directory is set (`nodeSrcDirectoryDev`, `nodeSrcDirectoryProd`), creates its
  output directory (`nodeOutDirectoryDev`/`nodeOutDirectoryProd`, default `build/node`; nothing the plug-in
  runs writes to it) on every build, and registers the tasks below. For a mode without a source directory
  it logs an error on every build and registers no tasks for that mode.

Tasks, all in the group `nodejs` (`Dev`/`Development` use `nodeSrcDirectoryDev`, `Prod`/`Production` use
`nodeSrcDirectoryProd`):

| Task | Runs | Depends on |
|---|---|---|
| `yarnInstallAllDev`, `yarnInstallAllProd` | `yarn install` in the Node.js source directory | the Kotlin yarn set-up, the `nodeModule` configuration, and `compileDevelopmentLibraryKotlinJs` (or `compileProductionLibraryKotlinJs` when `production = true`; `Js` follows `jsTargetName`), the same for both modes |
| `<name>_jsIntegrationBuildDevelopment`, `<name>_jsIntegrationBuildProduction` | `yarn <command>` in the Node.js source directory, one task for each entry `name to "command"` in `developmentCommand` / `productionCommand` (the command is split at whitespace) | the root project's `:kotlinNodeJsSetup` (the build fails if the root project has none) and the matching `yarnInstallAll…` task |

The tasks run only when you run them (or a task that depends on them). When they run:

- **Processes:** yarn 1.x (from the Kotlin Gradle plug-in's yarn set-up) runs as a child process of
  Gradle, with Gradle's environment, using the `node` found on your `PATH` (not the Node.js that the
  Kotlin Gradle plug-in downloads). `yarn install` runs the install scripts of the packages it installs
  and of your own `package.json`, so their code runs with your permissions. Your own commands run
  whatever your `package.json` scripts say.
- **Network:** the Kotlin Gradle plug-in downloads Node.js (nodejs.org) and yarn (github.com/yarnpkg)
  if they are not already present, unless its download settings say otherwise. `yarn install` downloads
  the packages in the Node.js project's `package.json` and `yarn.lock` from yarn's default registry
  (registry.yarnpkg.com, a mirror of the npm registry) unless a `.yarnrc` or `.npmrc` in the project or
  your home directory says otherwise; those files can hold registry credentials, which yarn then uses.
- **Files:** yarn writes `node_modules/` and updates `yarn.lock` in the Node.js **source** directory (or
  in the root of its yarn workspace), outside the build directory, and fills its own cache in your home
  directory. Commit `yarn.lock` and review its changes.
- The plug-in itself makes no network connections and collects no telemetry.

## Security, defects and contributions

- Security vulnerabilities: report privately, see [SECURITY.md](SECURITY.md).
- Defects and questions: use the [issue tracker](https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin/issues).
- Public contributions are not accepted at the moment, see [CONTRIBUTING.md](CONTRIBUTING.md).
- Secure development: this repository follows the Secure Development Requirements for Libraries;
  see [SECURITY.md](SECURITY.md#secure-development-requirements) and the
  [compliance checklist](docs/security/compliance-checklist.md).

## Building

The Gradle build is in `net.akehurst.kotlin.gradle.plugin/` and needs JDK 17.

Dependencies are pinned and verified:

- Versions are in `gradle/libs.versions.toml`.
- The exact resolved versions, including transitive ones, are in the committed `*gradle.lockfile` files.
- The SHA-256 checksum of every downloaded artefact, and the PGP key of each publisher that signs, are in
  `gradle/verification-metadata.xml` and `gradle/verification-keyring.keys`. The build fails if an
  artefact does not match.

After changing a version in the catalogue or the Gradle version, update the lock files and the verification data in the same change:

```
./gradlew -I gradle/scripts/ide-sources.init.gradle.kts --refresh-dependencies --write-verification-metadata sha256 resolveAndLockAll --write-locks build -x functionalTest publishToMavenLocal dokkaGenerate cyclonedxBom idea
./gradlew functionalTest -PfunctionalTest.writeVerificationMetadata=sha256
./gradlew -I gradle/scripts/ide-sources.init.gradle.kts --write-verification-metadata sha256,pgp --export-keys build -x functionalTest publishToMavenLocal dokkaGenerate cyclonedxBom idea
./gradlew functionalTest -PfunctionalTest.writeVerificationMetadata=sha256,pgp
python3 gradle/scripts/pin-trusted-keys.py
```

`gradle/scripts/ide-sources.init.gradle.kts` and the `idea` task download what an IDE downloads when it
imports the build with sources. Because the plug-ins use `java-gradle-plugin`, that includes the sources of
the Groovy jars bundled in Gradle, which Gradle fetches with their module metadata from its "Gradle Libs"
repository (`https://repo.gradle.org`). The build itself never downloads them, so without the `idea` task
their metadata is missing from the file and an IDE import fails verification. Sources and javadoc jars
(`*-sources.jar`, `*-javadoc.jar`) are trusted by a rule in the file without a checksum: only an IDE uses
them, never a build classpath or a published jar. Their module metadata is verified like every other file.

IntelliJ IDEA also downloads the source zip of the Gradle version itself (`gradle-<version>-src.zip`) from
`https://services.gradle.org/distributions`. The `idea` task resolves it too, so its SHA-256 is recorded.
Gradle does not sign this zip: after a Gradle upgrade, compare the new checksum with the `.sha256` file
that Gradle publishes next to the zip (`gradle-<version>-src.zip.sha256`).

The last step narrows each trusted PGP key to the exact component versions in the file. Without it,
Gradle trusts a key for a whole group, and a new version from that group would be accepted without a
recorded checksum.

Check the diff of both files before committing. Never update them only to make an unexplained
verification failure go away. Gradle also creates `gradle/verification-keyring.gpg`; it is ignored, and only the `.keys` file
is committed. The build never contacts a key server (`key-servers enabled="false"`).

`publishToMavenLocal` needs no signing key: artefacts are signed only when a key is given.

`./gradlew build` also runs detekt (static analysis and formatting, through `check`) with the configuration in
`config/detekt/detekt.yml`: detekt's defaults, ktlint's formatting rules in the IntelliJ IDEA (Kotlin coding
conventions) style, a few changes to follow the owner's style, and this build's own rules from the `detekt-rules`
project (such as `ConstantFirstComparison`: `null == x`, not `x == null`). Findings that were there when detekt was
added are listed in each project's `detekt-baseline.xml`; a new finding fails the build. `./gradlew detekt --auto-correct`
fixes most formatting findings. CodeQL analyses the JVM code in CI.

`./gradlew build` also runs the functional tests (`functionalTest`, in `src/functionalTest`). They run
real Gradle builds with TestKit that apply each plug-in by id and version, with the Kotlin version in the
catalogue, once with the lowest and once with the highest supported Gradle version (`gradle-lowest` and
`gradle-highest` in the catalogue; tasks `functionalTestLowestGradle` and `functionalTestHighestGradle`).
The plug-in comes from a repository in the build output that it is published to first, and only that
repository may supply its group. The Gradle distributions are resolved by this build from
`services.gradle.org`, so they are locked and verified like any other dependency, including their PGP
signatures (Gradle's signing keys are published at https://gradle.org/keys/; a new Gradle version may be
signed by a new key, which then has to be added to the keyring). Each test build
verifies its own downloads (the Kotlin Gradle plug-in and the rest, from the Plugin Portal and Maven
Central) with a copy of `gradle/verification-metadata.xml` and the keyring, which trusts only the
plug-in under test without a checksum. That is why the regeneration commands above run the functional
tests twice: `-PfunctionalTest.writeVerificationMetadata` makes each test build add the entries it needs
to this repository's files.

## Releasing

Releases are published to the Gradle Plugin Portal only, from GitHub Actions, never from a personal
computer. The version released is `project` in `gradle/libs.versions.toml` on `main`: the release pull
request from `inwork-<version>` into `main` sets it, without `-SNAPSHOT`. The owner starts the `Release`
workflow by hand on `main` (it takes no input) and approves the deployment to the `release` environment,
which holds the signing key and the Plugin Portal key.

The workflow first checks the version: it must be `X.Y.Z`, the catalogue must have no SNAPSHOT version
left, and the version must have no tag, no GitHub release or draft and no POM on the Plugin Portal. It
then builds and tests, signs every artefact with the CI key, publishes both plug-ins, and creates a
**draft** GitHub release for the commit with a CycloneDX SBOM for each plug-in, the plug-in jars and the
SHA-256 checksums of all published files. The owner fills in the change log of the draft and publishes
it, which creates the tag `v<version>`.

Each release has a signed build provenance attestation for all its published files (jars, sources and
javadoc jars, POMs, module metadata and signatures) and its SBOMs, issued by GitHub for the release
workflow run. Check a jar with
`gh attestation verify <jar> --repo dhakehurst/net.akehurst.kotlin.gradle.plugin`.

The jars are reproducible: they contain the version, git commit and commit time, but no build time,
host or file timestamps, so two builds of the same commit with the same JDK (Temurin 17) give
byte-identical jars. CI checks this on every change (two builds on the same runner).

The jars, SBOMs and checksums attached to the GitHub release come from the same Gradle run that
uploads to the Plugin Portal.

Owner set-up of the `release` environment: required reviewer (the owner), deployment branches limited to
`main`, and the secrets `SIGNING_KEY`, `SIGNING_KEY_PASSWORD`, `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

If a release fails part-way: before `publishPlugins` uploads, nothing is published and the workflow can be
run again. If the Plugin Portal already has the version (it never replaces one) but the draft GitHub
release is missing, re-run the failed "Create the draft GitHub release" job, which takes the assets saved
on the run (if that job failed after it created the draft, delete the partial draft first); if only one plug-in was uploaded, bump `project`
in `gradle/libs.versions.toml` on `main` (through the usual pull request) and release the next patch version.

The CI job "Release dry run" runs the same build on every change, signing with a throwaway key and
publishing only to the runner's Maven local.
