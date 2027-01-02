# SSH client for GrapheneOS and Android

A local-first, security-focused native Android SSH client named **SSH**, published by **surNameServers**. GrapheneOS is the primary target; the intended baseline is Pixel 9-family devices and newer. The repository is `surNameServers/SSH`.

> **Project status: functional SSH client, experimental release state.** The app now has local host/group persistence, an encrypted Vault, three selectable SSH engines, a live terminal, strict host-key trust, and a working end-to-end connection path. A real connection to Nexus has been verified by the project owner. Broad Android CI, server interoperability, terminal-device, and YubiKey hardware acceptance gates remain; see [Implementation status](docs/implementation-status.md) for the exact verified scope.

## Start here

| Document | Purpose |
|---|---|
| [AI and contributor handoff](docs/ai-agent-handoff.md) | How coding agents and human contributors should work in this repository |
| [Product requirements](docs/product-requirements.md) | Current confirmed product behavior and scope |
| [Decision log (Q&A)](docs/decision-log.md) | Questions asked, answers/decisions recorded, rationale, and unresolved questions |
| [Implementation status](docs/implementation-status.md) | What exists versus what is planned, partial, or unverified |
| [Product goals](docs/goals.md) | Product vision, feature scope, and deferred areas |
| [Architecture](docs/architecture.md) | Application boundaries and dependency direction |
| [Project rules](docs/rules.md) | Non-negotiable security and workflow constraints |
| [Privacy and permissions](docs/privacy-and-permissions.md) | Data handling, permission policy, network behavior |
| [Engineering standards](docs/engineering-standards.md) | Code quality, test strategy, CI expectations |
| [SSH engine evaluation](docs/ssh-engine-evaluation.md) | Candidate engine research and acceptance gates |
| [To do later](docs/to-do-later.md) | Explicitly deferred integrations and external prerequisites |

When documents appear to disagree, use this precedence:
1. The latest explicit user decision recorded in `docs/product-requirements.md` and `docs/decision-log.md`.
2. Security and repository invariants in `docs/rules.md` and `docs/privacy-and-permissions.md`.
3. Architecture and engineering standards.
4. Older exploratory goals or implementation notes.

Do not silently resolve a material conflict by choosing the more convenient implementation. Record the conflict and propose a decision.

## Product summary

The intended product is a polished daily-use SSH client with:
- Saved hosts, nested groups, reusable identities, and per-host configuration.
- A secure local vault for passwords, SSH keys, identity metadata, and known-host trust.
- Strict SSH host-key verification and explicit user-controlled reconnect behavior.
- A high-quality terminal, bounded scrollback, copy/paste, configurable keyboard shortcuts, and at most two split panes.
- A lightweight editor for existing remote configuration files.
- Insert-only command suggestions plus explicitly executable, reviewable command macros.
- Encrypted selective backups and carefully designed device-to-device/QR transfer.
- YubiKey FIDO2 USB as the highest-priority hardware authenticator integration; NFC is targeted if practical. PIV is separate and deferred pending evidence.
- Hybrid post-quantum key exchange where supported by both peers and the selected engine.

The app is local-first: no mandatory account, cloud sync, telemetry, advertising, or tracking. Do not add unrelated network endpoints or broad Android permissions.

## Non-negotiable behavior and security rules

- **One identity, one explicit credential reference.** Never try a list of credentials in sequence or silently fall back.
- **Host trust fails closed.** Unknown keys require a manual decision. Changed known keys hard-fail until explicit resolution. Imported trust is not equivalent to locally verified trust.
- **No automatic reconnect.** After network loss, offer Reconnect or Disconnect; reconnect only after the user chooses it. Do not restore sessions or reconnect on app launch.
- **No hidden execution.** Command suggestions and selected library entries insert text only. Macro steps must be visible/reviewable; destructive actions require appropriate confirmation.
- **No silent privilege escalation.** Remote editing is for existing files. No remote file/directory creation or automatic sudo retry.
- **Secrets stay secret.** No plaintext credentials in backups, QR payloads, logs, crash reports, notifications, or clipboard by default.
- **Preserve platform protections.** Do not request root, accessibility, overlays, all-files access, broad package visibility, or other unrelated privileges.
- **Do not overstate capabilities.** Hardware backing, biometric behavior, FIDO capabilities, algorithm support, and feature status must be based on runtime evidence.

See [Project rules](docs/rules.md) and [Product requirements](docs/product-requirements.md) for the full specification.

## Platform and build baseline

Current repository configuration:
- Kotlin with Jetpack Compose.
- JDK 17.
- Android Gradle Plugin 9.5.3.
- Kotlin Compose plugin 2.4.21.
- Gradle Wrapper 9.9.4 (used by local builds and CI).
- Compile SDK Android API 37.2.
- Target SDK 36 pending Android 17 behavior review.
- Minimum SDK 29.
- One Android application Gradle module.
- Application ID / namespace: `com.surnameservers.ssh`.

Changing the application ID establishes a new Android application identity. Existing installations under the previous ID are not updated in place, and their app-private data is not automatically migrated to the new identity.

Build commands from the repository root:

```sh
./gradlew :app:detekt
./gradlew :app:lintDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Detekt 2.0.0-alpha.7 runs through the Gradle plugin against the app module, using Kotlin 2.4.21 (the compiler version against which this Detekt release was built). Its reports are written to `app/build/reports/detekt/`. CircleCI uses the checked-in Gradle Wrapper, caches Gradle dependencies, runs static analysis, lint/unit tests/debug APK assembly in one Gradle invocation on its Android machine image, and uploads the debug APK and build reports. CircleCI runs on `main` only; GitHub Actions handles pull-request verification. API 37.2 is installed explicitly because the Android image's preinstalled SDK platforms do not include it. Do not invent a successful build result: check the actual CI run and, for platform-sensitive behavior, test on a supported GrapheneOS device.

## Repository workflow

1. Read [AI and contributor handoff](docs/ai-agent-handoff.md) and applicable docs before editing.
2. Inspect current branch, working tree, relevant source, tests, and CI.
3. Create a focused branch from current `main`.
4. Implement one reviewable slice; keep security boundaries explicit.
5. Add/run focused tests, then proportionate broader checks.
6. Update implementation status and decision records when behavior or decisions change.
7. Open a pull request with scope, risks, test evidence, and unverified items.
8. Never push changes directly to `main`. Never merge a PR without explicit user authorization.

## Naming and branding

The company/publisher identity is **surNameServers**. The consumer-facing application name is **SSH**. The approved Android namespace and application ID are `com.surnameservers.ssh`; Kotlin sources use `com.surnameservers.ssh` under `app/src/main/java/com/surnameservers/ssh/`. The repository remains `surNameServers/SSH`. GrapheneOS references in this README and technical documentation describe the supported target platform, not application branding.

## Contributing

Before adding a dependency, review maintenance, license, transitive dependencies, permissions, network behavior, security history, and compatibility. Do not copy GPL/AGPL code without an explicit licensing decision. Keep docs honest: planned is not implemented; implemented is not verified.

## License

This project is licensed under the Apache License 2.0. See [LICENSE](LICENSE) for the complete terms.
