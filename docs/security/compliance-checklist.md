# Compliance checklist

This repository follows the Secure Development Requirements for Libraries, version 0.11:
https://github.com/dhakehurst/requirements-secure-development/tree/4853791e1a81023457cd56f3506780c380dfdddf
(document 01, with annex A1 for Kotlin and Gradle).

Status: **met**, **partly**, **not met**, **n/a**. Where a requirement is not fully met, this list gives
only the status and a target date (GOV-09).

Last checked: 2026-12-04, against `inwork-2.4.10`.

| Id | Requirement | Status | Evidence |
|----|-------------|--------|----------|
| GOV-01 | Named owner (a person) | met | [SECURITY.md](../../SECURITY.md#owner) |
| GOV-03 | Set and version recorded | met | [SECURITY.md](../../SECURITY.md#secure-development-requirements), [AGENTS.md](../../AGENTS.md) |
| GOV-09 | Public compliance record | met | This file |
| GOV-10 | No user or sector information in public repositories | met | [AGENTS.md](../../AGENTS.md) |
| SRC-02 | Least-privilege repository access | met | Repository settings |
| SRC-03 | Multi-factor authentication | met | The owner's GitHub account uses multi-factor authentication; the owner signs in to the Gradle Plugin Portal with that GitHub account |
| SRC-04 | Protected main branch | met | Branch ruleset on `main` and `inwork-*`: no deletion or force-push, pull request and required checks, including the review check |
| SRC-05 | Every change reviewed by another session | met | Review records on each pull request, checked by the required [Review](../../.github/workflows/review.yml) check; rules in [AGENTS.md](../../AGENTS.md) |
| SRC-07 | No secrets in repository or files | met | Secret scan of the full history in [CI](../../.github/workflows/ci.yml) |
| SRC-08 | Secret scanning | met | GitHub secret scanning with push protection; gitleaks in [CI](../../.github/workflows/ci.yml) |
| DEP-01 | Trusted dependency sources | met | Repositories only in [settings.gradle.kts](../../net.akehurst.kotlin.gradle.plugin/settings.gradle.kts) (Maven Central, Gradle Plugin Portal) |
| DEP-02 | Pinned and verified dependencies | met | [Version catalogue](../../net.akehurst.kotlin.gradle.plugin/gradle/libs.versions.toml), lock files, [verification metadata](../../net.akehurst.kotlin.gradle.plugin/gradle/verification-metadata.xml); CI actions pinned by commit hash |
| DEP-03 | New dependencies checked and approved | met | Owner approves each new runtime dependency on its pull request |
| DEP-05 | Vulnerability scanning | met | [OSV scan](../../.github/workflows/vulnerability-scan.yml), [assessments](../../osv-scanner.toml), Dependabot alerts |
| DEP-08 | Open source licence, dependency licences known | met | [LICENSE.txt](../../LICENSE.txt) (Apache-2.0) and [NOTICE.txt](../../NOTICE.txt), also in every jar; dependency licences in the SBOMs |
| DEP-09 | SBOM per release | met | CycloneDX SBOM per plug-in attached to each GitHub release by the [Release workflow](../../.github/workflows/release.yml) |
| BLD-02 | Releases built in CI | met | [Release workflow](../../.github/workflows/release.yml) |
| BLD-04 | Least-privilege CI | met | Read-only token by default; write permissions and secrets only in the release jobs that need them, and `security-events: write` for the CodeQL upload |
| BLD-06 | Signed artefacts with checksums | met | Signed jars and SHA-256 checksums on each release, and a build provenance attestation by the [Release workflow](../../.github/workflows/release.yml) |
| LIB-01 | Published from CI by the person, with scoped credentials | met | Release workflow started by the owner, in the `release` environment, from `main` only |
| LIB-03 | Published versions never changed | met | [Release workflow](../../.github/workflows/release.yml) refuses a version that has a tag, a GitHub release or draft, or a POM on the Plugin Portal; the Plugin Portal does not accept a version twice |
| TST-01 | Automated tests block merges | met | Unit and functional tests in [CI](../../.github/workflows/ci.yml), required checks in the branch ruleset |
| VUL-01 | Security policy | met | [SECURITY.md](../../SECURITY.md) |
| LIB-11 | Response expectations stated | met | [SECURITY.md](../../SECURITY.md#what-to-expect) |
| VUL-05 | Security advisories | met | GitHub security advisories ([SECURITY.md](../../SECURITY.md#what-to-expect)) |
| VUL-09 | Coordinated disclosure | met | Private vulnerability reporting ([SECURITY.md](../../SECURITY.md#reporting-a-vulnerability)) |
| LIB-07 | No hidden network use or telemetry | met | [README: What the plug-ins do to your build](../../README.md#what-the-plug-ins-do-to-your-build) |
| LIB-12 | Public repository and history | met | This repository |
| LIB-13 | User guide | met | [README](../../README.md#add-the-plugin) |
| LIB-14 | Defect reporting and public discussion | met | [README](../../README.md#security-defects-and-contributions), GitHub issues |
| LIB-15 | Contribution statement | met | [CONTRIBUTING.md](../../CONTRIBUTING.md) |
| LIB-16 | No binaries in the repository | met | Only the Gradle wrapper jar, validated in [CI](../../.github/workflows/ci.yml) |
| LIB-17 | Repositories listed | n/a | Single repository |
| AGT-03 | Agents sandboxed, least privilege | met | Agents work in a sandbox without publishing or signing credentials; releases are signed only in the `release` environment |
| AGT-05 | No changes to protected settings or releases | met | [AGENTS.md](../../AGENTS.md) |
| AGT-06 | No weakening of checks | met | [AGENTS.md](../../AGENTS.md); review records |
| AGT-18 | Agents keep private context out of public text | met | [AGENTS.md](../../AGENTS.md) |

OSPS Baseline 2026.08.28 Level 1: met (all requirements of the set are met or n/a).
