
# Gradle, CI, and Documentation Instructions

## Scope
Apply to Gradle build files, `gradle.properties`, `.github/workflows/**/*.yml`, `README.md`, and `docs/**/*.md`.

## Build baseline
Preserve the documented baseline unless a change is intentionally reviewed:
- JDK 17.
- Gradle 9.9.3 in CI.
- Android Gradle Plugin 9.5.3.
- Kotlin Compose plugin 2.4.20.
- Compile SDK Android API 37.2.
- Target SDK 36 pending Android 17 behavior review.
- Minimum SDK 29.
- Application ID and namespace `com.surnameservers.ssh`.

The repository does not currently commit a Gradle Wrapper. Do not claim wrapper-based builds or add wrapper files incidentally.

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

The current repository does not have a Gradle dependency lockfile or Gradle verification metadata. Do not claim transitive dependency locking or vulnerability scanning is enforced. Recommend a suitable Gradle locking and verification approach as a separate engineering change.

## GitHub Actions
Preserve the Android CI workflow's:
- `contents: read` permission.
- Pinned action references.
- `persist-credentials: false` checkout behavior.
- Concurrency and cancellation policy.
- Application identity checks.
- Android Lint task.
- Unit-test task.
- Debug APK build and artifact upload.

Do not remove, weaken, skip, or make workflow checks permissive to resolve a review finding. Review changes to action permissions, secrets, artifact handling, supply-chain exposure, and build inputs.

## Current CI checks
The checked-in workflow runs:
- Application identity and Kotlin package-path verification.
- `gradle :app:lintDebug`.
- `gradle :app:testDebugUnitTest`.
- `gradle :app:assembleDebug`.
- Debug APK artifact upload.

Do not report Detekt, ktlint/Spotless, dependency vulnerability scanning, instrumentation tests, or GrapheneOS device tests as existing CI gates until they are configured and actually run.

## Documentation
Keep README and implementation status aligned with actual code.
Distinguish:
- Planned.
- Preview-only.
- Implemented.
- Tested.
- Runtime-integrated.
- Verified on a physical device.

Do not turn product requirements or candidate evaluations into claims that a feature is implemented. Record significant decisions and their rationale in the decision log.
