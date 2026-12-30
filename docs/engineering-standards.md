# Engineering and Code-Quality Standards

## Status

**Decided baseline.** Apply these standards as the Android build and source code are introduced. Commands listed below become mandatory CI checks once their plugins and tasks are configured.

## 1. Maintainability

- Prefer straightforward Kotlin and explicit control flow over clever abstractions.
- Keep classes and functions focused; separate UI, persistence, protocol, cryptographic, and platform responsibilities.
- Use immutable models for application and UI state.
- Keep interfaces narrow and introduce abstractions at real boundaries, especially SSH, host trust, credentials, persistence, and external authenticators.
- Avoid global mutable state, service locators, hidden I/O, and implicit fallback behavior.
- Do not build generic frameworks for hypothetical future features.
- Comments should explain security rationale, non-obvious constraints, or surprising behavior—not narrate each line.
- Document architecture decisions and significant tradeoffs in the repository.

## 2. Kotlin and Android conventions

- Kotlin is the implementation language.
- Jetpack Compose is the UI toolkit for new screens.
- Follow official Kotlin coding conventions and Android guidance.
- Use lifecycle-aware collection for observable UI state.
- Keep Android framework types out of core business rules where practical.
- Avoid blocking I/O on the main thread.
- Use structured concurrency and explicit cancellation behavior.
- Treat process death, activity recreation, rotation, and backgrounding as normal lifecycle events.

## 3. Automated quality gates

Adopt and configure:

- Android Lint for Android-specific correctness and compatibility.
- Detekt for Kotlin static analysis.
- Spotless with ktlint (or an equivalent single, consistently configured formatter) for formatting.
- Unit tests for domain rules, parsers, state transitions, persistence behavior, and security policy.
- Instrumentation/UI tests for Android integration and permission-sensitive workflows.
- Dependency vulnerability and license review as part of dependency changes.

Do not add multiple overlapping formatters or linters without a demonstrated need. Pin tool versions and keep configuration in the repository.

**Current repository reality:** the checked-in Android CI workflow currently runs Android Lint, unit tests, and a debug build. Detekt, Spotless/ktlint, dependency vulnerability scanning, and instrumented GrapheneOS/device tests are standards to adopt, not currently configured CI gates. Do not report them as running until the corresponding tasks/workflows exist.

Once configured, CI should run at minimum:

- formatting check;
- static analysis;
- Android lint;
- unit tests;
- debug build.

Instrumented tests should run on an emulator/device in an appropriate CI lane and on supported GrapheneOS devices before release. Record which API level, device model, OS build, and hardware authenticator were actually tested.

## 4. Test strategy

Tests must cover failure behavior, not only successful flows. Priority cases include:

- unknown and changed SSH host keys;
- authentication cancellation and failure;
- explicit identity selection and no credential fallback;
- Keystore unavailable, invalidated, or non-hardware-backed cases;
- vault lock/unlock and process death;
- malformed or tampered encrypted backup;
- import conflict and imported-host-trust labeling;
- permission denial and revocation;
- remote file conflict and permission denial;
- session cancellation and reconnection only after user action;
- secret redaction and absence from logs/notifications/clipboard;
- no unexpected network activity.

Use deterministic fakes at external boundaries and real implementations where they can be exercised safely. Tests should assert observable behavior, not private implementation details.

## 5. Dependency and supply-chain policy

Before adding a dependency, record:

- exact artifact and version;
- upstream repository and maintenance status;
- license and transitive license implications;
- permissions and manifest contributions;
- network, telemetry, and data-collection behavior;
- known vulnerabilities and update policy;
- reason the dependency is preferable to platform APIs or a smaller alternative.

Prefer maintained, well-documented dependencies with reproducible releases. Pin versions; enable dependency verification/locking where compatible with the selected Gradle setup. Avoid dynamic versions and unreviewed binary blobs.

No GPL/AGPL code may be copied or incorporated without an explicit licensing decision and review under `docs/rules.md`.

## 6. Pull-request discipline

- Every change goes through a branch and pull request targeting `main`.
- PRs should state user-visible behavior, security implications, permission changes, dependencies/licenses, and verification performed.
- Keep PRs small enough to review.
- Do not claim tests or builds passed unless they were actually run and their result recorded.
- Security-sensitive changes require focused tests and explicit reviewer attention.
