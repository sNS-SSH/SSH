# Application Architecture

## Status

**Decided baseline.** This document settles the initial application architecture. It does not select the SSH implementation, terminal renderer, persistence engine, cryptographic provider, or FIDO stack; those require separate evidence-backed decisions.

## 1. Platform and language

- Build a native Android application in Kotlin.
- Use Jetpack Compose for new application UI.
- Use AndroidX lifecycle-aware state collection and Kotlin coroutines/Flow for asynchronous state.
- Target the agreed GrapheneOS-first device range while retaining compatibility with standard Android APIs where security properties are equivalent.
- Keep platform-specific code at narrow Android integration boundaries.

This is a deliberate choice: Kotlin and Compose are the strongest fit for a modern native Android application and are consistent with current Android architecture guidance and the practices visible in maintained Android projects.

## 2. Initial project shape

Start with **one Android application Gradle module** and a package-by-feature source layout. Do not create a large set of Gradle modules before there are stable boundaries or a demonstrated build-time, ownership, reuse, or test-isolation benefit.

Within the app module, keep responsibilities explicit:

- `app`: application composition, Android entry points, navigation, and dependency wiring.
- `ui`: Compose design system, theme, reusable presentation components, and screen state holders.
- `features/connections`: saved hosts, groups, and connection setup.
- `features/sessions`: active SSH sessions, terminal interaction, panes, and session lifecycle.
- `features/vault`: identities, credentials, key metadata, and vault interaction.
- `features/settings`: preferences, appearance, and security audit presentation.
- `domain`: only business rules and use cases that are non-trivial, reused, or security-sensitive enough to benefit from a stable application-level contract.
- `data`: repositories and persistence adapters.
- `ssh`: SSH protocol engine adapter, host-key verification, authentication orchestration, and remote operations.
- `security`: credential boundaries, cryptographic policy, Keystore integration, secret-handling utilities, and security-sensitive platform adapters.

The exact package names may evolve, but responsibilities and dependency direction must remain clear. Do not create empty abstractions or packages solely to match this list.

## 3. Dependency direction

- Compose screens render immutable UI state and dispatch user actions.
- ViewModels/state holders coordinate screen behavior and expose observable state; they do not open databases, sockets, or credential files directly.
- Repositories are the application-facing boundary to persisted data and external data sources.
- Domain use cases are introduced when they encapsulate meaningful rules or shared workflows, not as boilerplate wrappers around every repository method.
- SSH and credential implementations sit behind narrow interfaces owned by the application/domain boundary.
- UI code must never receive raw private-key material or reusable passwords merely to display metadata.
- Android framework dependencies should be confined to platform adapters and app entry points wherever practical.

Prefer unidirectional data flow: user actions flow inward; immutable state flows outward. Keep state transitions deterministic and testable.

## 4. Security boundaries

Treat these as separate concerns with explicit contracts:

1. **Connection configuration** — host, port, selected identity reference, and user preferences.
2. **Host trust** — known-host records and verification decisions; unknown or changed keys fail closed.
3. **Authentication** — one explicitly selected identity and one credential; no credential roulette or silent fallback.
4. **Credential custody** — Keystore keys, app-vault keys, passwords, and external FIDO authenticators remain distinct credential types.
5. **SSH transport** — protocol negotiation, encrypted channel, and connection lifecycle.
6. **Terminal** — byte/character stream translation and rendering; never silently execute suggestions.
7. **Remote operations** — explicit, permission-scoped actions with observable failure and conflict handling.

Do not let a generic connection object become a bag of secrets or combine host trust, authentication, transport, and UI state into one class.

## 5. Persistence and local-first behavior

- Local app data is the source of truth for saved hosts, groups, preferences, and vault metadata.
- No account, cloud synchronization, analytics backend, or remote configuration service is required.
- Select a persistence library only after evaluating migration behavior, encryption boundaries, backup behavior, maintenance, and license.
- Credential bytes and secret-bearing records must have an explicit storage and key-management design before persistence is implemented.
- OS/device backup must not silently export vault secrets. The eventual backup policy must be tested and documented; the app's explicit encrypted export flow remains the supported migration mechanism.

## 6. Session and profile lifecycle

- Preserve in-process active session state across ordinary Android configuration changes such as rotation where the selected terminal/SSH implementation supports it; do not recreate or reconnect the transport solely because the UI is recreated.
- Do not persist restorable live-session entries across process/app restart and do not auto-reconnect on launch.
- Multiple local profiles are desired only if isolation can be enforced across hosts, groups, preferences, vault records, host trust, and backup/import scope. If the initial persistence design cannot guarantee this, defer profiles explicitly rather than implementing partial isolation.

## 7. Modularity policy

Begin with one app module. Extract a Gradle module only when at least one of these is true:

- The component has a stable API and a meaningful implementation boundary.
- Independent testing or build isolation provides measurable value.
- Multiple features genuinely share the implementation.
- A security boundary benefits from compile-time dependency restrictions.
- Build performance or team ownership justifies the added configuration.

When a module is extracted, keep public API surface small and implementation details internal. Avoid circular dependencies and avoid splitting modules merely to imitate another project's directory tree.

## 8. Decisions intentionally deferred

These are not implicitly selected by this document:

- Production SSH library approval and verified algorithm matrix (see [SSH engine evaluation](ssh-engine-evaluation.md)). The preferred proof-of-concept candidate is `cbssh`; it is not approved for production until Android hardware-key transport and protocol acceptance gates pass.
- Terminal emulator/renderer.
- Database and encryption-at-rest implementation.
- Dependency injection framework.
- Credential-vault key hierarchy and unlock implementation.
- FIDO authenticator library and supported transports.
- QR transfer protocol and cryptographic construction.
- Minimum/target SDK and exact Gradle/AGP/Kotlin versions.
- Distribution and signing pipeline.

Each significant choice requires a separate decision record covering maintenance, security, compatibility, licensing, and verification.

## 9. Reference-project use

The project may study architecture, tests, permission strategy, and engineering practices in GrapheneOS Camera, Thunderbird for Android, Bitwarden, Aegis, Organic Maps, Fossify, Signal, ConnectBot, Now in Android, and AnkiDroid.

Reference code is not automatically approved for reuse. Copying or adapting code requires provenance, license, dependency, and security review. In particular, GPL/AGPL code must not be incorporated without an explicit licensing decision under the project rules.

## 10. Sources

- Android Developers, [Recommendations for Android architecture](https://developer.android.com/topic/architecture/recommendations).
- Android Developers, [Guide to app architecture](https://developer.android.com/topic/architecture).
- Thunderbird for Android, [Architecture](https://thunderbird.github.io/thunderbird-android/docs/latest/architecture/index.html) and [Engineering quality practices](https://thunderbird.github.io/thunderbird-android/docs/latest/contributing/development-environment.html).
- Google, [Now in Android](https://github.com/android/nowinandroid).
