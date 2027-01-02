# Repository instructions for coding agents

This file is the mandatory entry point for AI coding agents and automated contributors.

## Before making changes

1. Read [the AI agent handoff](docs/ai-agent-handoff.md).
2. Read the relevant product and engineering sources of truth:
   - `docs/rules.md`
   - `docs/product-requirements.md`
   - `docs/implementation-status.md`
   - `docs/architecture.md`
   - `docs/privacy-and-permissions.md`
   - `docs/engineering-standards.md`
   - `docs/decision-log.md`
3. Read the applicable scoped instructions under `.ai/instructions/`:
   - Android/Kotlin: `android-kotlin.md`
   - Gradle, CI, and documentation: `gradle-ci-docs.md`
   - SSH-wide and security boundaries: `ssh.md`
4. For SSH, terminal, FIDO, or cryptographic changes, also read `docs/ssh-engine-evaluation.md`.

## Non-negotiable rules

- Treat product requirements, security rules, privacy constraints, and explicit user decisions as authoritative. Surface conflicts; do not invent a resolution.
- Do not invent APIs, library capabilities, protocol behavior, platform guarantees, CI behavior, or test coverage. Verify against checked-in source, pinned upstream documentation/source, and executable tests.
- Do not infer that a feature works because a UI, model, interface, placeholder, or test exists. Distinguish planned, implemented, tested, runtime-integrated, and physically verified behavior.
- Preserve local-first operation, least privilege, strict host-key trust, explicit identity selection, no credential fallback, no silent downgrade, and explicit user control over reconnect and command execution.
- Never weaken security controls, tests, lint rules, or validation gates to obtain a passing build. Obtain explicit user authorization before weakening a security boundary.
- Do not add dependencies, permissions, telemetry, services, or network destinations without reviewing provenance, licensing, manifest effects, privacy, and necessity.
- Keep changes focused. Do not refactor unrelated code or create speculative abstractions.
- Never push directly to `main` or merge a pull request without explicit user authorization.

## Mandatory linting and verification

Before considering any code change complete:

1. Inspect the affected code and identify applicable lint, formatting,
   static-analysis, and test checks.
2. Run the relevant checks using the repository's Gradle wrapper.
3. Run formatting checks. Never silently reformat unrelated files.
4. Fix violations introduced by the changes.
5. Rerun all affected checks after making fixes.
6. Review the final diff for accidental changes and suppressed warnings.

For Android/Kotlin changes, the verification sequence is:

- `./gradlew spotlessCheck` (once configured)
- `./gradlew detekt` (if the Gradle task is configured)
- `./gradlew :app:lintDebug`
- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:assembleDebug`

Do not claim a check passed unless its command actually completed
successfully.

If a check cannot be executed, explicitly identify it as NOT RUN,
explain why, and provide the evidence still available.

Never weaken lint rules, tests, or static-analysis configuration merely
to make a build pass. Any suppression must have a specific justification.

## Verification and CI

- Use the checked-in Gradle Wrapper and the toolchain documented in `docs/building-debug-apk.md`.
- The currently configured lint task is Android Lint: `:app:lintDebug`. Kotlin formatting via Spotless/ktlint and Detekt static analysis are desired but are not configured until their plugins and tasks are actually added.
- Android GitHub Actions CI is manual-dispatch-only. For a same-repository PR, select its exact head branch using **Actions → Android CI → Run workflow**; a push or PR does not trigger it automatically.
- For a fork PR, the workflow must run against a branch in the base repository. Record the PR's full head commit SHA and fork clone URL, fetch that exact commit (for example, `git fetch <fork-url> <PR_HEAD_SHA>`), create a uniquely named branch at `FETCH_HEAD` (for example, `git switch -c ci/pr-<number>-<short-sha> FETCH_HEAD`), and push that branch to the base repository's `origin`. Do not cherry-pick or recreate the commit. Verify the mirror is identical with `git ls-remote origin refs/heads/ci/pr-<number>-<short-sha>` and compare its full SHA character-for-character with the PR head SHA before dispatching.
- In **Actions → Android CI → Run workflow**, select the mirrored base-repository branch. After dispatch, verify the run's `GITHUB_SHA`/commit SHA is exactly the PR head SHA. If it differs, the run does not validate that PR revision. Delete the temporary mirror branch after verification if it is no longer needed.
- CircleCI Android builds are restricted to `main`. Do not trigger CircleCI for feature branches or PRs.
- A successful APK artifact upload is not proof that lint and tests passed. Require the complete workflow to succeed and verify the artifact corresponds to the tested commit.
- Report exact commands, commit SHA, workflow result, and artifact evidence. State untested device, GrapheneOS, and hardware behavior explicitly.

When in doubt, stop and ask rather than coding beyond the documented product, security, or platform contract.
