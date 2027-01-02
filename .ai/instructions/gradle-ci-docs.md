# Gradle, CI, and Documentation Instructions

## Scope
Apply to Gradle build files, `gradle.properties`, `.github/workflows/**/*.yml`, `README.md`, and `docs/**/*.md`.

## Build baseline
Preserve the documented baseline unless a change is intentionally reviewed:
- JDK 17.
- Gradle Wrapper 9.9.4 (the checked-in `gradlew` is authoritative).
- Android Gradle Plugin 9.5.3.
- Kotlin Compose plugin 2.4.20.
- Compile SDK Android API 37.2.
- Target SDK 36 pending Android 17 behavior review.
- Minimum SDK 29.
- Application ID and namespace `com.surnameservers.ssh`.

Use `./gradlew` for local and CI builds. Do not install a separate Gradle distribution or bypass the checked-in wrapper.

## App and CI environment
- The app is a single Android application module using Kotlin, Jetpack Compose, AndroidX, SQLite, three SSH client engines, YubiKit Android APIs, and ConnectBot terminal support.
- JVM tests use JUnit 5, JUnit Vintage for legacy JUnit 4/Robolectric tests, Robolectric Android resources, and an embedded Apache MINA SSHD server.
- Embedded SSH integration tests bind loopback TCP sockets and create temporary files. A Linux CircleCI executor supports these tests; an Android emulator is not required for the current unit-test suite.
- CircleCI's Android machine image includes Android SDK tooling and older platform packages, but this project compiles against API 37.2. Explicitly install `platforms;android-37.2` and the required build tools.
- Hardware-dependent USB/NFC YubiKey behavior, real GrapheneOS behavior, and physical terminal behavior cannot be established by JVM/Robolectric CI. Keep those acceptance tests separate and do not claim them as covered by CI.
- Run the Android lint, JVM unit tests, and debug APK assembly from one Gradle invocation when practical to avoid repeated Gradle startup and configuration work.

## Dependency changes
Before adding or changing a dependency, review:
- Exact artifact and version.
- Upstream maintenance and provenance.
- License and transitive license implications.
- Transitive dependency tree.
- Manifest permissions and platform compatibility.
- Network, telemetry, and data-collection behavior.
- Known vulnerabilities and update policy.
- Whether a platform API or smaller dependency is preferable.

Avoid dynamic versions and unreviewed binary blobs. Keep dependency versions explicit and reproducible.

The repository does not have a Gradle dependency lockfile or Gradle verification metadata. Do not claim transitive dependency locking or dependency verification is enforced.

## Linting contract
- The only currently configured lint task is Android Lint: `:app:lintDebug`.
- Android Lint checks Android-specific APIs, resources, manifest declarations, and platform issues; it is not Kotlin formatting or comprehensive Kotlin static analysis.
- Spotless/ktlint and Detekt are documented desired quality gates, but are not installed or CI-enforced yet. Do not assume their plugins or tasks exist.
- Any introduction of formatter/static-analysis tooling must pin versions, commit configuration, avoid broad source exclusions, and add the exact check tasks to both the documented local command and GitHub workflow. Keep CircleCI main-only and do not add duplicate paid runs without approval.

## GitHub Actions
Preserve:
- `contents: read` permission.
- Pinned action references.
- `persist-credentials: false` checkout behavior.
- Concurrency and cancellation policy.
- Application identity checks.
- Android Lint task.
- Unit-test task.
- Debug APK build and artifact upload.

Do not weaken checks to resolve a review finding. Review action permissions, secrets, artifact handling, supply-chain exposure, and build inputs.

## CircleCI
- Use the Android machine image because it supplies the Android SDK; install API 37.2 because the image's preinstalled platform set does not include it.
- Use the checked-in Gradle Wrapper.
- Cache only Gradle dependency and wrapper directories, keyed by wrapper and build files.
- Run CircleCI on `main` only. GitHub Actions Android CI is also manual-dispatch-only, not automatic PR validation: a maintainer must select the PR branch under Actions → Android CI → Run workflow. Do not describe it as an automatic PR check.
- Use Gradle's normal JUnit XML output directory with `store_test_results`. Do not use Smarter Testing/test-suite splitting unless there is a measured need and the additional cost is approved.
- Preserve APK and build-report artifacts.

## Current CI checks
The Android workflow runs:
- Application identity and Kotlin package-path verification where configured.
- `:app:lintDebug`.
- `:app:testDebugUnitTest`.
- `:app:assembleDebug`.
- Debug APK artifact upload.

Do not report Detekt, ktlint/Spotless, dependency vulnerability scanning, instrumentation tests, or GrapheneOS device tests as existing CI gates until configured and run.

## Pre-merge verification
- Select the exact PR head branch in the manual Android CI workflow and wait for the complete job to finish.
- Require successful application-identity checks, lint, all unit tests, and debug APK assembly; artifact upload alone is not a pass.
- If Android Lint fails, reproduce it locally with `./gradlew :app:lintDebug --stacktrace`. Inspect `app/build/reports/lint-results-debug.html` and, when present, `app/build/reports/lint-results-debug.xml`; use the task output to confirm the actual report path if the variant or Android Gradle Plugin changes. Inspect JUnit XML for test failures. Do not weaken tests or lint rules to make CI green.
- Confirm the uploaded APK is non-empty and corresponds to the tested commit. Record the commit SHA and artifact/run URL.
- CircleCI runs only on `main`; do not trigger it for feature branches or PRs.
- GitHub branch protection/required checks must be verified in repository settings; a manually dispatched workflow does not automatically become a required PR status check.

## Documentation
Keep README and implementation status aligned with actual code. Distinguish planned, preview-only, implemented, tested, runtime-integrated, and physically verified behavior. Do not turn product requirements into claims that a feature is implemented.
