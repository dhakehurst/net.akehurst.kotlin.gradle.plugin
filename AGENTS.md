# Instructions for code agents

This repository follows the Secure Development Requirements for Libraries, version 0.14 (draft).
Read these documents at that version before you change anything, and apply them to every change:

- [01 Requirements](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/01-requirements.md)
- [02 Guidance for code agents](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/02-agent-guidance.md)
- [A1 Kotlin and Gradle annex](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/A1-kotlin-multiplatform-annex.md)

Read them there, or fetch them into your scratch area. Never commit a copy of them to this repository.
Where these instructions and the person who owns the repository differ, ask the person.

## Branches and changes

- `main` holds the latest release. Development happens on `inwork-<version>` (for example
  `inwork-2.4.10`), where the version is a SNAPSHOT. Releases are made from `main` only.
- Make every change on its own branch, with a pull request into the `inwork-<version>` branch.
  Never push to `main` or to an `inwork-<version>` branch directly.
- A separate agent session, not the one that wrote the change, reviews every pull request
  (document 02, section 3). The reviewer runs as a session of its own: a sub-agent started inside the
  author's session does not count, because it shares the author's session. The reviewer reads the
  pull request text and its comments for the reasons behind the change, reviews the current head
  commit, and then:
  1. posts the review record as a comment on the pull request, in this form:

     ```
     ## Review record

     Reviewer: <session link>, <model>
     Head commit: <full 40-character SHA of the head commit reviewed>

     <each finding, with its severity and a suggested fix; for a re-review, each earlier finding
     with the author's answer and whether the reviewer accepts it>

     Result: approve
     ```

     The last line is `Result: approve` or `Result: changes requested`;
  2. re-runs the failed jobs of the "Review" workflow run for that head commit. The "Review" check
     passes only when a record from the owner's account approves the exact head commit
     (`.github/workflows/review.yml`).
- The author answers each finding on the pull request, by a fix or a reason, before asking for the
  next review.
- Only the reviewing session posts the review record and re-runs the "Review" check (SRC-04,
  SRC-05). The author never does either, for its own change or on behalf of the reviewer, and never
  approves its own change. If the reviewer cannot post the record or re-run the check, it says so, and
  the author asks the owner what to do.
- A new commit on the pull request, including a merge from its base branch, fails the "Review" check
  until it is reviewed. That review may refer to the earlier record and cover only the new commits.
- Merge an `inwork` pull request only when CI is green on its current head, including the "Review"
  check, and it is up to date with its base. The pull request from `inwork-<version>`
  into `main` is made for a release. Like every pull request, a separate agent session reviews it,
  posts its review record and re-runs the "Review" check; the owner then reviews it too and merges it.
  The owner also approves every change to CI workflows, publishing or signing configuration, and
  these instruction files before it reaches `main`.
- Never change the settings of the repository, the CI system or the registry (branch protection,
  access rights, the `release` environment and its secrets, signing and publishing credentials, agent
  permissions), start the Release workflow or publish a release, publish an advisory, or approve your
  own pull request (AGT-05). Propose them to the owner instead.
- A new direct dependency is checked before it is added (document 02, section 6), and the check is
  written in the pull request text. A new direct runtime dependency of a plug-in (one declared with
  `implementation`, `api` or `runtimeOnly`) also needs the owner's approval before it is merged
  (DEP-03). Ask the owner for that approval in your conversation with them, not in the pull request
  text. Once they approve, record it in the pull request text ("Approved by the owner on <date>")
  before merging. A new test-only or build-only dependency is approved by the review. New transitive
  dependencies show up in the lock files; name them in the pull request text.
- Commits made by an agent say so with a `Co-Authored-By` line, and name the person who asked for the
  work with a `Requested-by:` line giving their GitHub user name.
- Never disable, skip or weaken a test, a check or the verification files to make a change pass
  (AGT-06). If a check cannot be made to pass, report it.
- Everything written here is public: code, comments, commit messages, pull request texts and issue
  comments. Never name the projects, products or organisations that use these plug-ins, or any
  other private context (GOV-09, GOV-10, AGT-18). Questions for the owner do not go in pull request
  descriptions.

## The plug-ins

- The README states the supported Kotlin and Gradle versions (`gradle-lowest`, `gradle-highest` in the
  version catalogue). Change them only with the owner's approval, and keep the README true.
- Each release has the version number of the Kotlin version it is built for. exportPublic uses the
  Kotlin compiler's internal API and works only with that Kotlin version (see `KotlinVersionCheck`
  and the README), so a Kotlin upgrade is a new release, not a dependency bump.
- Both plug-ins are published to the Gradle Plugin Portal only, by the Release workflow
  (`.github/workflows/release.yml`). What each plug-in does to a user's build is described in the
  README; keep that section true when you change what they do (LIB-07).

## Building

See [README.md](README.md#building). The Gradle build is in `net.akehurst.kotlin.gradle.plugin/`, and the
paths below are relative to it, except `osv-scanner.toml` at the repository root. The build needs JDK 17.
`./gradlew build` also runs the functional tests with the lowest and the highest supported Gradle version
(KMP-13); their test builds download the Kotlin Gradle plug-in and verify it with a copy of this build's
verification files. Dependencies are locked and verified: after any change to a dependency or plug-in version,
regenerate the lock files and the verification data with all the steps in the README, in that order, and
check the diff of `gradle/verification-metadata.xml`. These points are easy to miss:

- Run the sha256 pass with `--refresh-dependencies` first, then the `sha256,pgp --export-keys` pass,
  each followed by the functional tests with `-PfunctionalTest.writeVerificationMetadata`, then
  `gradle/scripts/pin-trusted-keys.py`. A pgp pass alone writes no checksum for artefacts that a
  trusted key covers, and those then fail on a fresh CI runner.
- An artefact signed by a key that is in the keyring but not trusted for that artefact fails even
  with a checksum: trust the key for that exact version.
- Gradle never removes entries: delete those of versions no longer used by hand.
- `gradle/verification-metadata.xml` trusts every `*-sources.jar` and `*-javadoc.jar` by file name, without a
  checksum, because only an IDE downloads them. The build must never resolve such a jar for its own use (on a
  classpath, as a tool input or in a published artefact). If a change needs one, stop and ask the owner: a checksum
  recorded for a jar that the rule matches is never checked, so the rule would first have to be narrowed so that it
  no longer matches that jar.
- A new advisory found by the OSV scan is fixed by moving to a fixed version where one exists.
  Where there is no fixed version, or the only fix needs a Kotlin upgrade (which is a new release of
  the plug-ins, not a dependency update; see "The plug-ins"), check whether the vulnerable code is
  reachable from this build or the published plug-ins. An assessment may only conclude that the
  plug-ins are not affected: if the vulnerable code is reachable from the published plug-ins, stop and
  ask the owner what to do (for example, make the Kotlin upgrade now). Otherwise ask the owner, and
  record the accepted assessment, with its reason, in `osv-scanner.toml`. An assessment for an advisory
  that a newer Kotlin version fixes says that the fix comes with the next Kotlin upgrade. Do not give
  an assessment an expiry date: it is checked again when the dependency or the advisory changes, and
  at the next Kotlin upgrade (DEP-05).
- Compiler warnings fail the build (KMP-10). Fix the cause; keep a warning only with a `@Suppress`
  and a comment saying why.
- detekt runs in `check` (KMP-14). Fix every new finding; do not add findings to a `detekt-baseline.xml`
  or turn a rule off to make a change pass. To keep code that a rule flags on purpose, use `@Suppress` with a
  comment saying why. The owner's style choices are in `config/detekt/detekt.yml`; change them only with the
  owner's approval.
- Builds and jars must stay reproducible (KMP-11): no build time, host or user in what is built. The
  CI "Release dry run" job rebuilds everything it publishes and compares the files.
