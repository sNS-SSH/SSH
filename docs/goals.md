# Product Goals and Scope

This document describes the product vision and broad feature scope. Detailed current behavior is governed by [product requirements](product-requirements.md); decision history is in [decision log](decision-log.md); actual implementation state is in [implementation status](implementation-status.md).

## 1. Product vision

Build a polished, dependable, security-first native Android SSH client for daily administration, with a premium interaction model while remaining local-first and especially well suited to GrapheneOS.

Primary goals:
- Excellent SSH terminal and connection management.
- Strong local credential and identity management.
- Thoughtful GrapheneOS/Android security integration.
- Fast, configurable terminal workflows and command productivity.
- A useful lightweight remote configuration-file editor.
- Reliable encrypted backup and device migration without mandatory cloud services.

Primary target: GrapheneOS on Pixel 9-family devices and newer. Earlier Pixel devices may work but are not a requirement.

The company/publisher is **surNameServers**. The consumer-facing app name is **SSH**. GrapheneOS is the target platform, not the app name. The approved Android namespace and application ID are `com.surnameservers.ssh`; preserve this identity.

## 2. Product principles

- Native Kotlin and Jetpack Compose.
- Local-first; no mandatory account, cloud sync, telemetry, advertising, or tracking.
- Security-first without unnecessary friction.
- No root, broad permissions, accessibility privilege, or security bypass for normal features.
- Preserve platform exploit protections and explain features that cannot safely be supported.
- Keep SSH engine, credential vault, connection management, terminal renderer, and UI modularly separated.
- Planned features must not be described as implemented or verified.

## 3. Main navigation

Use a fixed four-position bottom navigation:
1. **Connections** — saved hosts, groups, and connection setup.
2. **Active** — currently established sessions.
3. **Reserved** — intentionally left available for a future feature.
4. **Vault** — keys, passwords, identities, and security.

There is no Home tab and no server overview dashboard.

Hosts may belong to multiple groups; groups may be nested. A saved identity can be reused across hosts or dedicated to one host. Each host explicitly references the identity used to connect.

## 4. Connections and sessions

Agreed scope includes saved hosts, groups, host-specific terminal themes and quick-keyboard layouts, port forwarding/tunnels, connection health checks, user-controlled wake locks, optional agent forwarding with a clear risk explanation, up to two simultaneous terminal panes, and environment-aware terminal defaults.

Environment color defaults (customizable):
- Production: red tint.
- Development: soft green.
- Testing: amber.
- Personal: purple.
- Staging: blue.

A connection may override the environment/default selection.

**Session lifecycle clarification:** active sessions should survive ordinary configuration changes such as rotation without recreating or reconnecting the SSH transport where feasible. However, sessions must not appear as restorable entries after process/app restart, and the app must not auto-reconnect on launch. This current requirement supersedes earlier exploratory wording about restoring sessions.

Deferred/not initial scope: jump hosts, server overview dashboard, SFTP client, remote log viewer, terminal recording. Mosh may be considered only if straightforward and does not delay core SSH.

## 5. Vault, keys, passwords, and identities

Vault sections: SSH Keys, Passwords & Credentials, Identities, Security & Access.

Keep Android Keystore keys, app-vault keys, and external FIDO authenticators distinct. Each identity has exactly one credential reference. Ed25519 is the preferred classical SSH user-authentication key where supported; do not confuse user-authentication signatures with key exchange. Hardware/FIDO private keys are not exportable.

YubiKey FIDO2 USB is the highest-priority hardware integration; NFC is targeted in the same release if reasonable. PIV is a separate capability from FIDO2 with its own independent integration acceptance-test gate; it is not implemented or available. See [product requirements](product-requirements.md) and [SSH engine evaluation](ssh-engine-evaluation.md).

## 6. Terminal and quick keyboard

The first functional terminal release must support text selection, copy/paste, and bounded configurable scrollback. Quick-keyboard layouts are configurable, maximum two rows, and may include common navigation/modifier/function keys. Do not infer which keys a user's physical keyboard provides.

A saved sudo-password action, if implemented, must insert through the terminal input path, never the system clipboard; warn that remote shells may record terminal input. It must not imply automatic privilege escalation.

## 7. Appearance and themes

App UI theme and terminal theme are independent. The exploratory target is a 100-theme catalog with Light/Medium/Dark variants, custom theme editing, and a tasteful translucency/blur option. The default app theme is a Catppuccin-inspired dark purple; default terminal theme is “Hacker (Soft Green)”. Palette licensing, contrast, and blur performance must be verified before release. These goals do not mean all theme behavior is currently implemented.

## 8. Command library and macros

The command library supports names, commands, descriptions, categories/tags, favorites, ordering, and global/per-connection scope. Suggestions and selected saved commands insert text only. Executable aliases/macros must be visibly distinguished and explicitly invoked. Macros chain previously defined steps in order; every step is reviewable and destructive steps require confirmation. Never write aliases into remote shell startup files automatically.

History defaults per host and can be configured per-host/global/disabled, with host overrides as specified in product requirements.

## 9. Remote editor

A lightweight editor for existing remote files, not a full IDE. Target common configuration languages, line numbers, indentation, bracket matching, find/replace, tabs, undo/redo, local draft recovery, explicit save, and remote-change conflict detection. Preserve drafts on errors. No remote file/directory creation or silent sudo.

## 10. Backup and transfer

Use one Settings → Backups & transfer entry point. Select package contents. Encrypt packages containing credentials with a user-chosen passphrase. Support explicit import conflict strategies and preserve imported-trust labeling. Explore authenticated ephemeral device-to-device/QR transfer without cloud; QR is transport, not a substitute for encryption.

**Sharing clarification:** Android Sharesheet is allowed for explicit diagnostic-log export only. It is not allowed for backup or credential transfer. This current rule resolves older ambiguous wording.

## 11. Security, privacy, and non-goals

The Security screen provides vault-lock configuration and security posture information; it must not claim a live device audit unless it actually inspects live state. Settings → Security and Vault → Security & access share the same state. Known hosts have a dedicated readable management screen.

No mandatory account/cloud, ads, telemetry, root, accessibility, broad storage access, automatic credential fallback, silent reconnect, command replay, remote creation, or silent privilege escalation. SFTP, jump hosts, remote log viewer, terminal recording, PIV implementation, and other vendor-specific authenticator work remain outside the current implemented scope unless separately approved.

## 12. Technical and product decisions still open

See [Decision log — Open decisions](decision-log.md#10-open-decisions--do-not-invent-answers). Do not make up answers for engine, terminal, persistence, vault cryptography, FIDO, QR protocol, licensing, or release signing.
