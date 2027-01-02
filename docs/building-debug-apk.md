# Reproducible Debug APK Builds (GitHub Actions + CircleCI)

This document records the Android build toolchain and the CI-specific compatibility details discovered while getting this repository to build on GitHub Actions and CircleCI.

It is intentionally evidence-based:

- A dependency listed below is present in the checked-in build configuration and its role is identified from that configuration or the code it supports.
- A CI component is called **verified at step level** only when its setup, compile, lint, or artifact step has actually completed successfully.
- A successful APK build is not the same as a passing test suite. Do not describe a workflow as green unless its complete required job has a successful conclusion.
- Do not promote an unverified change from the current PR into the known-good baseline merely because it is committed.

## 1. Current build contract

| Component | Pinned value / location | What it does | Verification / notes | Version to avoid or defer |
|---|---|---|---|---|
| Java runtime and compiler | JDK 17 | Runs Gradle and compiles Java/Kotlin bytecode to JVM 17. Both Java source/target compatibility and Kotlin `jvmTarget` are 17. | GitHub Actions' **Set up JDK 17** step passed; CircleCI's JDK check and compilation ran on JDK 17. | Do not change to another JDK major as part of an unrelated CI edit. No higher JDK has been proven incompatible; JDK 21+ is simply not part of the verified baseline. |
| Gradle distribution | Checked-in Gradle Wrapper **9.9.4**; `gradle/wrapper/gradle-wrapper.properties` | Provides the exact Gradle runtime used locally and in both CI providers. The wrapper distribution checksum is committed. | CircleCI log ran Gradle 9.9.4 and reached Kotlin compilation and unit-test execution. GitHub Actions validates and invokes the wrapper. | Do not restore the old separately installed Gradle **9.9.3** path. That created a second, independently managed Gradle version; the wrapper is authoritative. |
| Android Gradle Plugin | **9.5.3** in root `build.gradle.kts` | Supplies Android Gradle tasks, variants, SDK integration, packaging, lint, and APK assembly. | The app and test Kotlin compilation tasks completed in the CircleCI log using this configured plugin. | No specific newer AGP version has been demonstrated to fail. Keep the checked-in pin until a deliberate upgrade passes both providers. |
| Kotlin Compose compiler plugin | **2.4.20** in root `build.gradle.kts` | Compiles Kotlin sources and integrates the Compose compiler with the Android module. | `:app:compileDebugKotlin` and `:app:compileDebugUnitTestKotlin` completed in the supplied CircleCI log. | No specific newer Kotlin version has been demonstrated to fail. Keep the checked-in pin until upgraded and verified. |
| Android compile SDK | API **37.2** | Provides Android platform APIs used to compile the app. | GitHub Actions' SDK installation and platform verification steps passed. CircleCI explicitly installs this platform rather than assuming it is preinstalled. | CircleCI's Android machine image preinstalls platform SDKs only through API 35 in the image baseline reviewed. Do not assume API 37.2 is present; install it explicitly. |
| Android Build Tools | **36.0.0** | Provides Android packaging/build utilities used by the Android Gradle Plugin. | GitHub Actions installs and verifies this version before Gradle runs; CircleCI installs it with the platform. | No later Build Tools version has been proven incompatible. Keep this exact version in both CI configurations until a tested upgrade. |
| Android platform-tools | Installed by `android-actions/setup-android` in GitHub Actions; supplied by the CircleCI Android image | Android SDK command-line/device utilities. Current JVM/Robolectric CI does not launch an emulator or use a connected device. | GitHub SDK setup passed. | Not a reason to add an emulator to the current JVM test job. |
| CircleCI machine | `android:default`, resource class `medium` | Supplies Linux, Android SDK tooling, and machine execution for the Gradle build. | The supplied CircleCI log reached app compilation, test compilation, lint report generation, and test execution. The job still failed on tests, not on machine startup. | Avoid returning to `large` without measured need. The current suite is JVM/Robolectric and does not launch an emulator; `medium` is the lowest documented Android machine class. |
| Application identity | Namespace/application ID `com.surnameservers.ssh`; root project `SSH` | Determines the Android package identity and Kotlin package namespace. | GitHub Actions' application identity and Kotlin package-path checks passed. CircleCI also checks namespace, application ID, and wrapper version. | Do not change package ID or namespace as a build-environment upgrade; that changes app identity and install/update behavior. |
| Gradle invocation | `./gradlew --no-daemon --continue :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` | Runs APK assembly, lint, and JVM unit tests in one Gradle invocation. `--continue` lets independent tasks finish after another task fails; it does **not** convert a failed test into a passing build. | The build reached test execution and emitted lint reports. A debug APK artifact was also produced and downloaded from GitHub Actions run [53253787569](https://github.com/sNS-SSH/SSH/actions/runs/53253787569); that run was canceled before it could be treated as a complete passing verification. | Do not remove `--continue` if APK availability after an independent test failure is required. |
| Debug APK output | `app/build/outputs/apk/debug/app-debug.apk` | Installable debug APK produced by `:app:assembleDebug`. | A GitHub Actions artifact was downloaded and inspected. Artifact existence does not prove the tests passed. | Do not treat an APK from a failed/canceled workflow as a release or as evidence of a green job. |

## 2. Application and test dependencies

Versions below are the explicit declarations in `app/build.gradle.kts`. The purpose column describes the role each dependency plays in this app or its test environment; it does not imply that every integration test currently passes.

### Android UI and platform integration

| Dependency | Version | Function in this application |
|---|---:|---|
| AndroidX Compose BOM | `2026.12.00` | Aligns versions of the Compose libraries declared without individual versions. |
| `androidx.activity:activity-compose` | `1.13.0` | Connects Android Activity lifecycle/window behavior to Compose UI. |
| `androidx.compose.material3:material3` | BOM-managed | Material 3 UI components and theming. |
| `androidx.compose.material:material-icons-extended` | BOM-managed | Extended Material icon set. |
| `androidx.compose.ui:ui` | BOM-managed | Core Compose UI runtime and layout primitives. |
| `androidx.compose.ui:ui-tooling-preview` | BOM-managed | Compose preview annotations and tooling integration. |
| `androidx.compose.ui:ui-tooling` | BOM-managed, debug only | Debug UI inspection/tooling; not packaged in the release variant. |

### SSH, terminal, cryptography, and hardware-authentication integrations

| Dependency | Version | Function in this application |
|---|---:|---|
| `org.connectbot.sshlib:sshlib` | `0.7.0` | CBSSH-based SSH engine and its transport, channel, forwarding, and cryptographic implementation. |
| `com.hierynomus:sshj` | `0.50.0` | SSHJ-based SSH engine. |
| `com.github.mwiede:jsch` | `2.28.10` | JSch-based SSH engine. |
| `org.connectbot:termlib` | `0.5.2` | Terminal emulation support used by the SSH terminal UI. |
| `io.ktor:ktor-io` | `3.6.3` | Kotlin byte-channel and I/O primitives used by stream/forwarding adapters. |
| `org.bouncycastle:bcprov-jdk18on` | `1.87` | Bouncy Castle cryptographic provider; included to provide consistent Ed25519 support on Android API 29–32 as well as newer Android versions. |
| `com.yubico.yubikit:android` | `3.4.0` | Android-facing YubiKey USB/NFC discovery and device integration. |
| `com.yubico.yubikit:fido` | `3.4.0` | FIDO2/CTAP2 protocol APIs used for security-key authentication. |

### Unit, Robolectric, and embedded SSH test dependencies

| Dependency | Version | Function in the test environment |
|---|---:|---|
| JUnit BOM | `5.14.2` | Aligns JUnit 5 test dependency versions. |
| `org.junit.jupiter:junit-jupiter` | BOM-managed | JUnit 5 test API and engine for current tests. |
| `junit:junit` | `4.13.2` | Compile-time JUnit 4 API required by legacy Robolectric tests using `RobolectricTestRunner`. |
| `org.junit.vintage:junit-vintage-engine` | Version resolved by Gradle | Runs JUnit 4 tests on the JUnit Platform alongside JUnit 5 tests. |
| `org.junit.platform:junit-platform-launcher` | Version resolved by Gradle | Launches the JUnit Platform test suite from Gradle. |
| `org.robolectric:robolectric` | `4.18.1` | Runs Android-resource-aware tests on the JVM without booting an Android emulator. |
| `org.apache.sshd:sshd-core` | `2.21.0` | Embedded SSH server used as the peer in in-process SSH engine/integration tests. |

**Why no emulator is required for the current CI test task:** the configured unit-test suite uses JUnit, Robolectric, an embedded Apache MINA SSHD server, temporary files, and loopback TCP sockets. These tests do not boot an Android emulator or require a physical YubiKey. Emulator/device acceptance, real OpenSSH interoperability, GrapheneOS behavior, and USB/NFC hardware acceptance remain separate verification activities.

## 3. CI provider wiring

### GitHub Actions

Configuration: `.github/workflows/android.yml`

| Component | Function |
|---|---|
| `actions/checkout` (pinned commit; v7) | Checks out the repository without persisting the GitHub token in the workspace. |
| `actions/setup-java` (pinned commit; v6) | Installs JDK 17. |
| `gradle/actions/setup-gradle` (pinned commit; v6.5.0) | Configures Gradle and caching; wrapper validation is enabled. |
| `android-actions/setup-android` (pinned commit; v4) | Installs Android SDK command-line tooling/platform-tools. |
| `sdkmanager` | Installs `platforms;android-37.2` and `build-tools;36.0.0`. |
| `actions/upload-artifact` (pinned commit; v7) | Uploads JUnit reports and the debug APK. The APK upload is conditional on the APK file existing and runs after failures. |
| `concurrency.cancel-in-progress` | Cancels an older run in the same ref group when a newer commit arrives. A canceled run is not a passing verification. |

Android CI is manual-only: a maintainer must use **Actions → Android CI → Run workflow** to dispatch verification. Pushes and pull requests do not start Android CI automatically.

- For a PR from a branch in this repository, select the PR's exact head branch.
- For a fork PR, first mirror its exact head commit into a temporary branch in the base repository. Record the PR head's full commit SHA and fork clone URL; fetch that commit (for example, `git fetch <fork-url> <PR_HEAD_SHA>`), create a branch at `FETCH_HEAD` (for example, `git switch -c ci/pr-<number>-<short-sha> FETCH_HEAD`), and push it to the base repository's `origin`. Do not cherry-pick or recreate the commit. Verify the pushed branch with `git ls-remote origin refs/heads/ci/pr-<number>-<short-sha>` and compare the full SHA character-for-character with the PR head SHA.
- Select that mirrored branch in **Actions → Android CI → Run workflow**. Verify the resulting workflow run's commit SHA (`GITHUB_SHA`) exactly matches the PR head SHA; otherwise, it did not test the PR revision.

A workflow_dispatch run is not automatically a required PR check; verify branch protection/ruleset settings separately. CodeQL is a separate workflow and is not an APK build.

### CircleCI

Configuration: `.circleci/config.yml`

| Component | Function |
|---|---|
| `android:default` machine image | Supplies the Android-capable Linux machine and SDK tooling. |
| `resource_class: medium` | Uses the lowest documented Android machine class suitable for this JVM/Robolectric build; no emulator is launched. |
| JDK check/install step | Ensures both `java` and `javac` are JDK 17 before Gradle starts. |
| `sdkmanager` | Explicitly installs API 37.2 and Build Tools 36.0.0 instead of assuming the machine image contains them. |
| Gradle Wrapper | Ensures CircleCI runs the same committed Gradle distribution as local builds and GitHub Actions. |
| `restore_cache` / `save_cache` | Reuses Gradle dependency artifacts and the wrapper distribution. Cache keys include wrapper and Gradle build-file checksums. |
| `store_test_results` | Publishes Gradle's JUnit XML from `app/build/test-results/testDebugUnitTest`. |
| `store_artifacts` | Retains the debug APK, test XML, and Gradle reports for inspection. |
| Main-only branch filter | Restricts paid CircleCI Android machine jobs to `main`. GitHub Actions Android verification is also manual-only; maintainers must dispatch it explicitly for the branch they want to verify. |

The current branch also experiments with CircleCI `run.teardown` to preserve artifacts and cache after failure, cancellation, or timeout. This is **not yet part of the verified baseline**: it must be validated by an actual CircleCI run on `main` before relying on it.

## 4. Lint coverage and current gaps

The existing `:app:lintDebug` task is **Android Lint**. It checks Android-specific correctness, platform/API compatibility, manifest and resource issues, and related Android rules. It does not format Kotlin source and should not be described as a complete Kotlin lint/static-analysis suite.

The repository's intended quality gates are:

| Check | Intended tool/task | Current status |
|---|---|---|
| Android-specific lint | Android Gradle Plugin `:app:lintDebug` | Configured and included in both Android build configurations. |
| Kotlin formatting/style | Spotless with ktlint; `spotlessCheck` in CI and `spotlessApply` locally | Not installed/configured. |
| Kotlin static analysis | Detekt; `detekt` in CI | Not installed/configured. |

Do not add ad-hoc Kotlin lint plugins or claim these checks run until a separate reviewed change pins the plugin/engine versions, checks in the configuration (and any justified baseline), wires the tasks into GitHub Actions, and documents the local commands. Keep rules consistent across local development and CI. New violations must fail CI; suppressions need a specific reason and must not become broad package/source exclusions.

## 5. Test-result and artifact paths

| Output | Path | Consumed by |
|---|---|---|
| JUnit XML | `app/build/test-results/testDebugUnitTest/` | CircleCI `store_test_results`; GitHub Actions report artifact. |
| HTML test report | `app/build/reports/tests/testDebugUnitTest/` | Human-readable test diagnosis; uploaded by GitHub Actions. |
| Lint reports | `app/build/reports/lint-results-debug.html` and `lint-results-debug.sarif` | Human-readable lint findings and SARIF tooling. |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | GitHub Actions and CircleCI artifact storage. |

Use Gradle's normal JUnit XML output. Do not reintroduce the removed Smarter Testing/test-atom runner for this suite: the repository now invokes `:app:testDebugUnitTest` directly and stores its standard Gradle result directory.

## 6. Confirmed verification versus outstanding failures

The supplied CircleCI log proves that Gradle 9.9.4 started, app Kotlin compilation and test Kotlin compilation completed, and lint report generation completed. It then failed at `:app:testDebugUnitTest`: **139 tests completed, 5 failed, 2 skipped**. The five failures were in `PortForwardingEngineIntegrationTest` (ChaCha20-Poly1305, SSHJ key exchange, forwarding traffic, disconnect cleanup, and forwarding-denial behavior).

The GitHub Actions runs also produced and uploaded a debug APK artifact, but the relevant run was canceled before complete test verification. The current PR's latest workflow must finish successfully before the whole Android CI check can be called green.

Consequently:

- The toolchain rows above are verified at the specific step/task level stated in their evidence column.
- Do not claim that the complete CircleCI or GitHub Actions Android job is green based only on successful compilation, lint report generation, or APK artifact creation.
- Do not list the current PR's SSHJ/CBSSH integration changes or CircleCI teardown changes as proven fixes until the relevant full CI check passes.
- Do not suppress, skip, or weaken the five failing integration tests to obtain a green status.

## 7. Rebuild commands

From the repository root, with JDK 17 and Android SDK API 37.2 / Build Tools 36.0.0 installed:

```sh
./gradlew --version
./gradlew --no-daemon --continue \
  :app:assembleDebug \
  :app:lintDebug \
  :app:testDebugUnitTest
```

To run the configured Android Lint task alone:

```sh
./gradlew --no-daemon :app:lintDebug
```

To run the SSH forwarding integration tests in isolation:

```sh
./gradlew :app:testDebugUnitTest \
  --tests 'com.surnameservers.ssh.ssh.PortForwardingEngineIntegrationTest'
```

The debug APK, when assembly succeeds, is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 8. Upgrade policy

Treat the versions in this document and the Gradle build files as a coordinated, tested baseline, not a recommendation to always use the newest available release. Upgrade one compatibility layer at a time and require:

1. GitHub Actions setup, compilation, lint, unit tests, and APK artifact verification.
2. CircleCI main-branch setup, compilation, lint, unit tests, JUnit result publication, and APK artifact verification.
3. A real install and runtime acceptance test on a supported Android/GrapheneOS device for platform-sensitive changes.

At present, the only specifically superseded Gradle choice identified in the CI history is the separately installed Gradle 9.9.3 path; use the checked-in 9.9.4 wrapper instead. The app also intentionally keeps `targetSdk = 36` while Android 17 / target API 37 behavior is reviewed. No other higher tool or dependency version is recorded here as a known incompatibility unless a later CI run supplies evidence.
