# Reference Projects and Lessons

## Purpose

This is a curated study list for architecture, privacy, Android integration, and engineering quality. It is not a ranking, endorsement of every release, or approval to copy source code.

## Primary references

| Project | Study for | Reuse caution |
| --- | --- | --- |
| [GrapheneOS Camera](https://github.com/GrapheneOS/Camera) | GrapheneOS-oriented Android integration, platform conventions, permission discipline | Inspect current upstream and platform APIs; do not assume every GrapheneOS app convention applies to a third-party SSH app. |
| [Thunderbird for Android](https://github.com/thunderbird/thunderbird-android) | Architecture documentation, module boundaries, API/internal separation, Compose UI patterns, tests and quality gates | Large mature multi-app codebase; borrow principles, not its full modular structure. |
| [Bitwarden Android](https://github.com/bitwarden/android) | Vault workflows, credential handling, separation of responsibilities, testing | GPL-3.0; architecture study only unless licensing is explicitly approved. |
| [Aegis Authenticator](https://github.com/beemdevelopment/Aegis) | Encrypted local vault, biometric unlock, backup/import, sensitive-data UX | GPL-3.0-only; architecture study only unless licensing is explicitly approved. |
| [Organic Maps](https://github.com/organicmaps/organicmaps) | Offline-first behavior, data minimization, no-tracking product principles | Large native codebase with components under different licenses; inspect per component. |
| [Fossify](https://github.com/FossifyOrg) | Minimal-permission, offline-oriented Android app design | Check each repository and dependency license independently. |
| [Signal Android](https://github.com/signalapp/Signal-Android) | Security-sensitive data lifecycle, cryptographic boundaries, Android integration | Complex security-sensitive code; use as a study reference, not a blanket quality guarantee. |
| [ConnectBot](https://github.com/connectbot/connectbot) | SSH client workflows, terminal and connection concepts | Review current maintenance and license before any reuse. |
| [Now in Android](https://github.com/android/nowinandroid) | Modern Kotlin/Compose patterns, feature organization, testing | Reference application, not a production SSH client or a mandatory architecture template. |
| [AnkiDroid](https://github.com/ankidroid/Anki-Android) | Long-lived project maintenance, linting, tests, dependency discipline | GPL-3.0; architecture study only unless licensing is explicitly approved. |

## How the lessons are applied here

- Use GrapheneOS Camera as a platform-aware reference, not as a template for application architecture.
- Use Thunderbird's architecture documentation and quality practices while starting with fewer modules.
- Use Bitwarden and Aegis to reason about vault boundaries, encrypted local data, and backup safety.
- Use Organic Maps and Fossify to challenge every permission and network dependency.
- Use Signal as a reference for minimizing sensitive information exposed to external services.
- Use ConnectBot to study SSH and terminal workflows, while independently validating protocol security and current maintenance.
- Use Now in Android for modern Compose and Android conventions, adapting only what fits this app.
- Use AnkiDroid as an example of sustained maintenance and automated quality checks.

## Source-code reuse policy

Studying public source code does not grant permission to copy it. Before copying, adapting, or incorporating any implementation:

1. Identify the exact source file and upstream revision.
2. Verify the applicable license for that file and its dependencies.
3. Check compatibility with this repository's distribution and licensing plan.
4. Record required notices, attribution, source-offer, or reciprocal obligations.
5. Review security assumptions and test the adapted behavior independently.

GPL/AGPL reuse requires an explicit licensing decision. Until then, use these projects for ideas and independent implementation only.

## Distribution note

Availability through F-Droid or Accrescent is not itself a security certification. Evaluate the actual build provenance, signing identity, update metadata, permissions, and release process of each distribution channel.
