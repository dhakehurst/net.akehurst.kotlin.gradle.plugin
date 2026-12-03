# Instructions for code agents

This repository follows the Secure Development Requirements for Libraries, version 0.11 (draft).
Read these documents at that version before you change anything, and apply them to every change:

- [01 Requirements](https://github.com/dhakehurst/requirements-secure-development/blob/4853791e1a81023457cd56f3506780c380dfdddf/libraries/01-requirements.md)
- [02 Guidance for code agents](https://github.com/dhakehurst/requirements-secure-development/blob/4853791e1a81023457cd56f3506780c380dfdddf/libraries/02-agent-guidance.md)
- [A1 Kotlin and Gradle annex](https://github.com/dhakehurst/requirements-secure-development/blob/4853791e1a81023457cd56f3506780c380dfdddf/libraries/A1-kotlin-multiplatform-annex.md)

Read them there, or fetch them into your scratch area. Never commit a copy of them to this repository.
Where these instructions and the person who owns the repository differ, ask the person.

## Branches and changes

- `main` holds the latest release. Development happens on `inwork-<version>` (for example
  `inwork-2.4.10`), where the version is a SNAPSHOT. Releases are made from `main` only.
- Make every change on its own branch, with a pull request into the `inwork-<version>` branch.
  Never push to `main` or to an `inwork-<version>` branch directly.
- A separate agent session, not the one that wrote the change, reviews every pull request
  (document 02, section 3). The reviewer runs as a session of its own: a sub-agent started inside the
  author's session does not count, because it shares the author's session. The reviewer reviews the
  current head commit of the pull request, and then:
  1. posts the review record as a comment on the pull request. The record names the reviewer (its
     session link and model), the head commit it reviewed, each finding and how it was answered, and
     the result: approve, or changes requested;
  2. sets the commit status `review` on that head commit
     (`POST /repos/{owner}/{repo}/statuses/{sha}` with `context=review`): `success` for approve,
     `failure` for changes requested. Its description names the reviewing session, and its target URL
     is the review comment.
- Only the reviewing session posts the review record and sets the `review` status (SRC-04, SRC-05).
  The author never sets them, for its own change or on behalf of the reviewer, and never approves its
  own change. If the reviewer cannot post the record or set the status, it says so, and the author
  asks the owner what to do.
- A new commit on the pull request, including a merge from its base branch, has no `review` status,
  so it needs a new review. That review may refer to the earlier record and cover only the new commits.
- Merge an `inwork` pull request only when CI is green on its current head, it is up to date with its
  base, and the `review` status on that head is `success`. The pull request from `inwork-<version>`
  into `main` is made for a release, and the owner reviews and merges it. The owner also approves
  every change to CI workflows, publishing or signing configuration, and these instruction files
  before it reaches `main`.
- Never change the settings of the repository, the CI system or the registry (branch protection,
  access rights, the `release` environment and its secrets, signing and publishing credentials, agent
  permissions), start the Release workflow or publish a release, publish an advisory, or approve your
  own pull request (AGT-05). Propose them to the owner instead.
- A new direct runtime dependency of a plug-in (one declared with `implementation`, `api` or
  `runtimeOnly`) needs the owner's approval on its pull request before it is merged (DEP-03). Ask the
  owner for that approval in your conversation with them, not in the pull request text. New transitive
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

- Each release has the version number of the Kotlin version it is built for. exportPublic uses the
  Kotlin compiler's internal API and works only with that Kotlin version (see `KotlinVersionCheck`
  and the README), so a Kotlin upgrade is a new release, not a dependency bump.
- Both plug-ins are published to the Gradle Plugin Portal only, by the Release workflow
  (`.github/workflows/release.yml`). What each plug-in does to a user's build is described in the
  README; keep that section true when you change what they do (LIB-07).

## Building

See [README.md](README.md#building). The Gradle build is in `net.akehurst.kotlin.gradle.plugin/`, and the
paths below are relative to it, except `osv-scanner.toml` at the repository root. The build needs JDK 17.
`./gradlew build` also runs the functional tests, which download the Kotlin Gradle plug-in for their
test builds. Dependencies are locked and verified: after any change to a dependency or plug-in version,
regenerate the lock files and the verification data with all the steps in the README, in that order, and
check the diff of `gradle/verification-metadata.xml`. These points are easy to miss:

- Run the sha256 pass with `--refresh-dependencies` first, then the `sha256,pgp --export-keys` pass,
  then `gradle/scripts/pin-trusted-keys.py`. A pgp pass alone writes no checksum for artefacts that a
  trusted key covers, and those then fail on a fresh CI runner.
- An artefact signed by a key that is in the keyring but not trusted for that artefact fails even
  with a checksum: trust the key for that exact version.
- Gradle never removes entries: delete those of versions no longer used by hand.
- A new advisory found by the OSV scan is fixed by moving to a fixed version where one exists.
  Otherwise check whether the vulnerable code is reachable from this build or the published plug-ins,
  ask the owner, and record the accepted assessment, with its reason, in `osv-scanner.toml`. Do not
  give an assessment an expiry date: it is checked again when the dependency or the advisory changes
  (DEP-05).
- Builds and jars must stay reproducible (KMP-11): no build time, host or user in what is built. The
  CI "Release dry run" job rebuilds the jars and compares them.
