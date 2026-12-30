
# Android and Kotlin Engineering Instructions

## Scope
Apply to `app/src/**/*.kt`.

## Language and architecture
- Kotlin is the application language.
- Jetpack Compose is the UI toolkit.
- Keep the current single Android application Gradle module unless there is a demonstrated architectural or build benefit to splitting it.
- Follow Kotlin coding conventions and the repository's documented architecture.
- Prefer clear control flow, immutable models, narrow interfaces, and explicit state transitions.
- Avoid speculative abstractions, service locators, global mutable state, and unnecessary wrappers.

## Compose and application state
- Compose screens render immutable UI state and dispatch user actions.
- Keep navigation, state coordination, repositories, persistence, and protocol operations in their appropriate layers.
- Do not open databases, sockets, or credential files directly from UI composables.
- Do not put raw private-key material or reusable passwords in UI state.
- Preserve the agreed back-navigation behavior and unsaved-edit protection.
- Do not turn preview-only screens into claims of working features.

## Asynchronous work
- Use Kotlin coroutines and structured concurrency.
- Keep blocking I/O off the main thread.
- Propagate cancellation through connection and data operations.
- Do not swallow cancellation exceptions.
- Handle process death, activity recreation, backgrounding, and permission revocation deliberately.
- Avoid hidden work after a user cancels an operation.

## Persistence
- Keep persistence behind repository boundaries.
- Preserve foreign-key enforcement and data relationships.
- SQLite schema changes must use additive, versioned migrations.
- Never drop or silently recreate user connection data to simplify a migration.
- Preserve explicit profile, host, group, and identity isolation.
- Test migrations, deletion behavior, relationship integrity, and failure recovery.

## Validation and testing
- Validate host names, DNS names, IPv4, IPv6, usernames, and port ranges.
- Test malformed input, boundaries, duplicate records, cancellation, and failed persistence.
- Use deterministic fakes at external boundaries.
- Keep unit tests focused on observable behavior and security invariants.
- Current unit tests use JUnit 4 under `app/src/test/`.
- Do not claim instrumentation or device tests exist unless the corresponding test sources and CI execution are present.
- Do not weaken assertions to make a test pass.
