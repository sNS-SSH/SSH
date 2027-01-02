# AI Agent and Contributor Handoff

This document is the operational handoff for any AI coding agent, automated reviewer, or human contributor joining the project. It is intentionally explicit so independent contributors can work consistently without relying on chat history.

## 1. Mission

Build a polished, secure, local-first native Android SSH client for GrapheneOS-first devices. Implement the confirmed requirements incrementally, preserve user authority, and distinguish actual behavior from mock UI or planned capabilities.

The consumer-facing application name is **SSH**. The company/publisher name is **surNameServers**. The repository is `surNameServers/SSH`. The approved Android namespace and application ID are `com.surnameservers.ssh`; do not revert or independently rename this identity. GrapheneOS is the target operating system, not application branding.

## 2. Agent entry points and read these documents first

Required before implementation:
1. [Project rules](rules.md)
2. [Product requirements](product-requirements.md)
3. [Implementation status](implementation-status.md)
4. [Architecture](architecture.md)
5. [Privacy and permissions](privacy-and-permissions.md)
6. [Engineering standards](engineering-standards.md)
7. [Decision log](decision-log.md)
8. [SSH engine evaluation](ssh-engine-evaluation.md) for SSH, FIDO, terminal, or cryptography work.

Use the root [`AGENTS.md`](../AGENTS.md) as the repository-wide entry point and the README as an index, not as a replacement for these specifications. Read the relevant `.ai/instructions/` file for the type of work being performed.

## 3. Source-of-truth hierarchy

- Latest explicit user decisions in product requirements and decision log take precedence over older exploratory text.
- Project rules and privacy/security constraints are mandatory invariants.
- Architecture describes boundaries, not permission to pick unreviewed cryptographic components.
- Implementation status describes evidence about what exists; it does not override requirements.
- Older goals are useful context but must be reconciled when they conflict with newer decisions.

If a conflict changes product behavior, data handling, security, compatibility, or public interfaces, stop and surface it rather than silently guessing. Update the docs in the same PR after a decision is made.

## 4. Product constraints that must never be weakened

- Local-first; no mandatory account, cloud sync, telemetry, ads, tracking, or unrelated network requests.
- No root, broad storage access, accessibility service, overlays, device admin, usage access, or battery-optimization exemption for ordinary SSH.
- One identity has exactly one explicit authentication-method reference. Tailscale SSH is a non-secret username-only method; no credential roulette, sequential retry, or silent downgrade.
- Unknown host keys require manual approval; changed known keys fail closed until explicitly resolved.
- Imported trust must remain visibly distinct from locally verified trust.
- Network-loss reconnection requires an explicit user action. No automatic reconnect at launch or after process restart.
- Never silently elevate to sudo; remote editor only edits existing files.
- Command suggestions and library selections insert only. No implicit execution. Macros are transparent and reviewable.
- Backup packages containing credentials are encrypted with a user-chosen passphrase. Never place reusable plaintext secrets or the decryption secret in QR content.
- Keystore/FIDO keys are not exported as private key bytes; preserve references and explain re-enrollment.
- Never claim hardware backing, biometric enforcement, FIDO touch/PIN, PQ support, or GrapheneOS-specific behavior without evidence.

## 5. Architecture and implementation approach

The current baseline is a single Android Gradle module using Kotlin and Jetpack Compose. Organize code by feature while maintaining narrow boundaries between:
- UI and navigation;
- domain rules and state transitions;
- persistence/repositories;
- SSH transport and host-key verification;
- authentication and credential references;
- vault/key custody and Android Keystore;
- terminal stream/rendering;
- remote file operations;
- Android platform integration.

UI state must not contain raw private-key material or reusable passwords. Keep I/O off the main thread, use structured concurrency, make cancellation explicit, and test process death/backgrounding as normal lifecycle events. Avoid speculative abstractions and premature Gradle module splitting.

The user has explicitly approved three selectable SSH engines per connection: cbssh as the default, SSHJ, and mwiede/JSch. Experimental runtime adapters and the live terminal path are implemented. Follow the engine evaluation and decision log; preserve strict host trust and no-fallback rules. ConnectBot termlib/libvterm is integrated as the VT renderer; native ABI/device verification remains. FIDO2 USB/NFC is wired through cbssh and SSHJ; mwiede/JSch must fail closed for FIDO2 identities. PIV remains a separate integration-pending capability.

## 6. Priority implementation sequence

The current agreed sequence is:
1. Validate the experimental cbssh, SSHJ, and mwiede/JSch adapters with Android build/lint/unit tests and independent OpenSSH server interoperability.
2. Verify host-key trust and negative authentication paths across all engines; enforce negotiated-algorithm/security-profile requirements, including the JSch hybrid-KEX restriction.
3. Complete a real VT/ANSI terminal renderer, keyboard control mapping, resize, and lifecycle handling.
4. Complete YubiKey FIDO2 USB/NFC hardware acceptance through cbssh and SSHJ, including proof that SSHJ passes original SSH data and CTAP2 hashes it exactly once. PIV remains separately integration-pending with its own real-card acceptance gate.
5. Continue remote editor, command library/macros, encrypted backup/import, QR/device transfer, and diagnostics.

This sequence is a planning priority, not a commitment to implement unsafe or unverified integrations. Dependencies between work items may require reordering when evidence demonstrates it.

## 7. Working contract for every task

Before changing code:
- Inspect repository status, branch, current diff, relevant files, tests, manifests, dependency versions, and CI workflow.
- State the observable acceptance criteria and files/interfaces in scope.
- Identify relevant security boundaries and failure modes.
- Check whether an existing implementation or test already covers the requirement.
- Make the smallest coherent change; avoid unrelated cleanup.

During implementation:
- Prefer a focused failing test or deterministic reproduction for defects.
- Use immutable models and explicit state transitions.
- Fail closed at trust/authentication/backup boundaries.
- Keep dependency and licensing decisions documented.
- Do not install dependencies, change external systems, deploy, publish releases, or perform destructive actions unless explicitly authorized.

Before completion:
- Run focused checks, then formatting, Android lint, unit tests, and build checks as appropriate. Spotless/ktlint is configured; run `./gradlew spotlessCheck` to verify and `./gradlew spotlessApply` to format. Android Lint (`:app:lintDebug`) does not provide general Kotlin static analysis. Detekt remains unconfigured.
- For a PR, manually dispatch `.github/workflows/android.yml` against the exact PR branch. It does not run automatically on pull requests. CircleCI is main-only; never trigger it on a PR branch.
- Inspect the integrated diff for secrets, accidental API changes, generated noise, and unrelated edits.
- Map each acceptance criterion to direct evidence.
- Update docs and implementation status accurately.
- Report exact commands, exit results, device/environment gaps, and unverified behavior.
- Open a PR when requested. Never merge without explicit approval.

## 8. Parallel agents and independent review

The user expects multiple AI agents to contribute. Parallel work is useful only when scopes and write surfaces are independent.

Good parallel assignments:
- Read-only review of a specific requirement area.
- Independent dependency/license/security research with sources and date.
- Tests in separate modules/files after interfaces are fixed.
- Review of a proposed diff against a distinct risk checklist.
- Documentation review of a single assigned document.

Unsafe assignments:
- Multiple agents editing the same file, model, schema, dependency catalog, manifest, or shared interface.
- Concurrent changes to migrations, cryptographic policy, host trust, or credential formats.
- Parallel edits before the owning contract is agreed.

Every delegated task must specify: exact scope, files owned, expected output, prohibited changes, evidence required, and integration owner. The coordinator must inspect and verify all integrated work; summaries from other agents are not proof.

## 9. Testing expectations

At minimum, design tests for:
- IPv4/IPv6 and port/name validation boundaries;
- host/group many-to-many and nested group behavior;
- group deletion without accidental host deletion;
- duplicate host behavior without secret/trust duplication;
- one credential reference per identity;
- unknown, changed, imported, and locally verified host keys;
- auth cancellation and no fallback;
- immediate connection cancellation and reconnect only after user choice;
- vault lock, process death, Keystore invalidation and backup boundaries;
- encrypted backup tamper/corruption, wrong passphrase, and import conflict handling;
- remote file conflict/permission failure and draft preservation;
- command insertion versus explicit execution and destructive macro confirmation;
- secret redaction and absence from logs, notifications, clipboard, and QR;
- permission denial and no unexpected network activity.

Tests must assert externally meaningful behavior and independent expected results, not mirror implementation details.

## 10. Current limitations

The app now has experimental cbssh, SSHJ, and mwiede/JSch adapters, a per-host engine picker (cbssh default), strict host-key approval, Vault password/software-key authentication, explicit Tailscale SSH username-only authentication, a live SSH shell stream, and YubiKey FIDO2 USB/NFC signing through cbssh and SSHJ. The project owner has verified a real connection to Nexus from the app. Recent runtime hardening contains terminal write/resize failures, closes transports on cancellation, closes sessions on terminal disposal, and canonicalizes host identities across import and live trust callbacks. Regression-test source covers engine selection, host identity normalization, and FIDO2 signature framing, but no Android Gradle build, lint, unit-test execution, APK assembly, real SSH-server interoperability, or real YubiKey device acceptance has been completed. mwiede/JSch does not accept the app's FIDO2 signer. The terminal uses ConnectBot termlib/libvterm for VT/ANSI rendering; native ABI and real-device acceptance remain pending. Hybrid ML-KEM enforcement is implemented experimentally but negotiated algorithm evidence is outstanding. PIV remains a separate integration-pending capability. Encrypted backup remains unimplemented. Consult [Implementation status](implementation-status.md) before describing any capability to a user or reviewer.
