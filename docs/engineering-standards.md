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

**Current repository reality:** Spotless/ktlint is installed and `spotlessCheck` is wired into both the CircleCI main-branch build and the manually dispatched GitHub Actions verification workflow. Android Lint (`:app:lintDebug`), unit tests, and debug APK assembly remain separate gates. Android Lint does not replace Kotlin formatting or general Kotlin static analysis. Detekt, dependency vulnerability scanning, and instrumented GrapheneOS/device tests are not configured CI gates. Do not report them as running until the corresponding tasks/workflows exist.

### Linting policy

Treat linting as three distinct checks; do not call the existing Android Lint task comprehensive Kotlin linting:

1. **Android Lint** (`:app:lintDebug`) — Android API compatibility, manifest/resource issues, accessibility and platform correctness. Keep it enabled and make new errors fail CI.
2. **Kotlin formatting/style** — add one formatter/checker, preferably Spotless with a pinned ktlint engine. Configure a deterministic repository-wide style and run `spotlessCheck` in CI; provide `spotlessApply` for local remediation. Do not run competing formatters.
3. **Kotlin static analysis** — add Detekt with a pinned version and checked-in configuration, then run `detekt` (or the module-scoped task) in CI. Start with a deliberate baseline if legacy findings exist; do not hide new findings by expanding the baseline indiscriminately.

For all three checks:
- Pin plugin and engine versions; do not use dynamic versions.
- Keep configuration and any baseline in version control.
- Make CI fail on new violations; do not use blanket exclusions for production source.
- Require a narrowly scoped suppression with a reason and, where relevant, an issue reference. Prefer fixing the code over suppressing a rule.
- Keep generated code and build output excluded by explicit, narrow patterns; do not exclude whole source packages to get a green build.
- Document local commands and report which tasks actually ran.

Spotless/ktlint is configured as described above. Detekt remains a **proposed quality gate, not currently installed or executed**. Add its Gradle plugin/dependencies and CI task in a separate reviewed implementation change before describing it as enforced.

Once configured, CI should run at minimum:

- formatting check (`spotlessCheck`);
- Kotlin static analysis (`detekt`);
- Android lint (`:app:lintDebug`);
- unit tests (`:app:testDebugUnitTest`);
- debug build (`:app:assembleDebug`).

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
