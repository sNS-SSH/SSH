# Project Rules

These rules govern design and implementation of the surNameServers SSH client for GrapheneOS/Android. Product requirements and the decision log contain the detailed user-approved behavior; this file defines invariants that every contributor must preserve.

## 1. Pull request workflow

- Never commit, publish, or push changes directly to `main`. All repository changes must be made on a separate working branch and submitted through a pull request targeting `main`.
- Do not bypass the pull request workflow for documentation, configuration, code, or any other repository changes.
- Never merge a PR without explicit user authorization. Opening a PR is not permission to merge it.

## 2. Working process

- Read [docs/ai-agent-handoff.md](ai-agent-handoff.md), product requirements, implementation status, and relevant architecture/security docs before coding.
- Inspect repository state, existing conventions, tests, manifests, dependency configuration, and CI before changes.
- Settle material requirements before feature coding. Ask only when ambiguity changes behavior, public interfaces, data, safety, or scope; otherwise document a narrow assumption.
- Work incrementally. Keep changes scoped, reviewable, and test-backed.
- Do not claim a feature, security property, test, or platform capability exists unless implemented and verified.
- Do not silently change a settled product decision or weaken a security guarantee.
- Keep documentation aligned with implementation and decision history.
- Use parallel agents only for independent scopes with one owner per write surface; independently verify integrated output.

## 3. Platform and security principles

- Native Kotlin/Jetpack Compose Android application; GrapheneOS is the primary target, initially Pixel 9 family and newer.
- Preserve Android and GrapheneOS exploit mitigations. Do not disable or bypass protections.
- Prefer memory-safe approaches and minimize secret lifetime/copies. Clear mutable secret buffers when practical; do not promise zeroization of immutable/runtime-managed memory.
- Be precise about what the app controls versus what the OS, hardware, remote server, or authenticator controls.
- If a feature would require weakening a protection, seek a safer alternative. Otherwise leave it disabled and explain the concrete limitation.
- No root, broad storage access, accessibility privilege, overlays, device-admin, usage access, or unnecessary permission for ordinary SSH.
- Security-sensitive failures fail closed.
- Local-first: no mandatory account, cloud service, sync, telemetry, advertising, or tracking.

## 4. Credentials and authentication

- Separate SSH transport, authentication, credential storage, connection management, terminal rendering, and UI responsibilities.
- Distinguish Android Keystore keys, app-vault keys, and external FIDO authenticators.
- Never send private keys to a remote host. Never put reusable secrets in plaintext QR payloads, logs, crash reports, notifications, or clipboard except a narrowly scoped user-invoked clipboard action with a warning.
- Minimize secret lifetime/copies; do not promise impossible zeroization.
- Exactly one explicit credential reference per identity. No credential roulette, sequential fallback, or silent downgrade.
- Do not silently retry with a different identity or weaker authentication after failure.
- Biometric/device authorization, vault unlock, and external authenticator touch/PIN are distinct events. Report only what actually occurred.
- Hardware-backed/non-exportable/FIDO properties must be established from the real key/device API, not assumed.
- Hardware/FIDO private keys are not exportable; preserve references and explain reconnection/re-enrollment.

## 5. SSH host trust and remote operations

- Unknown host keys require an explicit manual user decision.
- Changed known host keys hard-fail until explicitly resolved. Never silently accept or replace a key.
- Imported known-host fingerprints remain visibly distinct from locally verified trust.
- Each host has one address, one port, and one connection profile.
- Connection timeout and keepalive are global settings, not per-host.
- Cancel connection attempts promptly and propagate cancellation.
- After network loss, offer Reconnect or Disconnect; reconnect only after explicit user choice. Do not auto-reconnect at launch or restore sessions after process restart.
- Remote editing is for existing files only. Do not create remote files/directories.
- Sudo is allowed only when the user explicitly invokes it and is authorized. Never silently elevate or retry with sudo.
- Preserve local drafts on permission errors and detect remote-file conflicts before overwrite.
- Suggestions and command-library selection insert only; macros are visible, ordered, reviewable, and require confirmation for destructive operations.

## 6. Export, import, and device transfer

- Backup files/packages containing credentials must be encrypted with a user-chosen passphrase.
- Never put plaintext reusable credentials or the decryption secret into QR content.
- QR/device transfer must use a reviewed authenticated encryption protocol; ephemeral keys and transfer state are discarded after completion.
- **Do not use Android Sharesheet or third-party app sharing for backup or credential transfer.**
- Diagnostic log export is a narrow exception: explicit user-initiated export via Android Sharesheet is allowed only for sanitized diagnostic logs.
- Validate imported package format/version and preview contents before applying.
- Offer explicit conflict handling (add, skip, replace, merge); never silently overwrite.
- Keystore-bound and FIDO credentials cannot be copied as private keys. Preserve references and explain re-enrollment/reconnection.
- Imported trust must not silently become locally verified.

## 7. UX and interaction safety

- Use clear labels and concise explanations for security-sensitive actions.
- Avoid unnecessary confirmation dialogs, but require confirmation for destructive actions.
- Disabled features explain the concrete reason.
- Respect user settings; do not infer keyboard capabilities or silently alter custom layouts.
- System back gesture/button and top-left arrow use the same nested navigation stack. Root behavior follows Android default. Unsaved edits need recovery/confirmation protection.
- No Home tab, server overview dashboard, jump-host feature, or initial SFTP client unless separately approved.

## 8. Dependencies and licensing

- Evaluate security, maintenance, platform compatibility, dependency tree, network behavior, manifest permissions, and license before adoption.
- Do not copy GPL/AGPL code into a differently licensed project without explicit licensing review.
- Prefer maintained components for complex terminal/protocol/editor subsystems over bespoke implementations.
- Record significant dependency choices, versions, provenance, and licenses.

## 9. Privacy and permission discipline

- Follow [docs/privacy-and-permissions.md](privacy-and-permissions.md).
- Declare only permissions required by implemented features; request optional runtime permissions at point of use.
- Prefer user-mediated Android APIs such as Storage Access Framework and USB attachment permission.
- Do not request location, contacts, broad package visibility, all-files access, accessibility, overlays, device-admin, usage access, or battery-optimization exemptions for ordinary SSH.
- Review merged manifest permissions, dependency network behavior, backup/data-extraction behavior, and sensitive-data exposure for every release candidate.
- Any telemetry, third-party diagnostics, ads, remote configuration, or extra network endpoint requires a separate explicit product decision and privacy review.

## 10. Verification and release discipline

- Test security boundaries and failure paths: host-key mismatch, auth failure/cancellation, permission denial, backup corruption, credential cancellation, remote edit conflicts, process death/recovery, and no-autoreconnect behavior.
- Test on supported GrapheneOS devices and Android versions where available; label untested combinations.
- Validate algorithm availability against the selected engine and actual platform/authenticator support. Never show unsupported algorithms as selectable.
- No production claim of FIDO, hardware backing, post-quantum support, or exploit-mitigation compatibility without evidence.
- Report commands, exit status, CI result, device details, and remaining verification gaps.
