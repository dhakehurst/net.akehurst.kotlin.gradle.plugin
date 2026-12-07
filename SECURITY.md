# Security Policy

## Reporting a vulnerability

Please report vulnerabilities privately, using GitHub's private vulnerability reporting:
[Report a vulnerability](https://github.com/dhakehurst/net.akehurst.kotlin.gradle.plugin/security/advisories/new)
(the "Security" tab of this repository, then "Report a vulnerability").

Do not open a public issue for a vulnerability.

Reports are received by the owner of this repository, David Akehurst (GitHub: `dhakehurst`).

## What to expect

This project is maintained voluntarily. Reports are handled on a best-effort basis; no response time
and no fix time are guaranteed. If you need guaranteed response or fix times, handle vulnerabilities in
these plugins within your own product.

When a vulnerability is fixed, a GitHub security advisory says which versions are affected, which
version contains the fix, how severe it is and what users should do.

## Supported versions

Only the latest release gets security fixes.

| Plugin | Supported version |
|---|---|
| `net.akehurst.kotlin.gradle.plugin.exportPublic` | latest release |
| `net.akehurst.kotlin.gradle.plugin.jsIntegration` | latest release |

These are Gradle plugins (exportPublic is also a Kotlin compiler plugin), so their code runs inside your
build with the build's full permissions.

## Owner

The owner, accountable for the security of this repository, is David Akehurst (GitHub: `dhakehurst`).
There is no deputy.

## Secure Development Requirements

This repository follows the Secure Development Requirements for Libraries, version 0.13:
https://github.com/dhakehurst/requirements-secure-development/tree/6d361108c9ae6ca1e96e4e4cf32475411ddba7b8
Compliance checklist: [docs/security/compliance-checklist.md](docs/security/compliance-checklist.md)
