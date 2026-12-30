# Product Requirements

This document records the user's confirmed product decisions as of 2026-12-24. These requirements guide implementation; entries in this document are not claims that the corresponding features are already implemented.

## Platform and product shape

- Native Kotlin and Jetpack Compose; GrapheneOS is the target platform, primarily Pixel 9 family and newer.
- Consumer-facing application name: **SSH**. Android namespace and application ID: `com.surnameservers.ssh`. GrapheneOS remains the target operating system, not part of application branding.
- First launch opens directly to Connections. No onboarding flow, first-launch pop-ups, Home tab, or dashboard.
- Local-first; no mandatory account, cloud sync, telemetry, advertising, or tracking.
- Build and distribute through GitHub initially. Distribution beyond GitHub is undecided.
- Support multiple independent local profiles if this can be designed without compromising the core architecture. Profile isolation must include hosts, groups, preferences, vault records, trust state, and backup scope. Never mix profile secrets or trust records.

## Connections and groups

- A host has one address, one SSH port, and one connection profile; no alternate address/port/profile list.
- Hosts can belong to multiple groups. Groups can be nested.
- Deleting a group must ask what to do with its members/descendants; never silently delete hosts.
- Users can duplicate host configurations. Duplicates must not duplicate secrets or silently inherit trust.
- Hosts support explicit identity assignment, environment, and per-host policy settings.
- Validate host names, DNS names/IP literals (IPv4 and IPv6), usernames, and port values before saving/connecting.
- Host configuration records must not contain private keys or reusable passwords.

## Identity, credentials, and vault

- Identities can be reused across multiple hosts and selected from the saved-host Authentication dropdown when the vault is unlocked. Host records persist only the identity ID, never credential material. Every identity has exactly one explicit authentication-method reference; this includes a non-secret Tailscale SSH method for tailnet-authenticated, username-only connections. No credential roulette or silent fallback.
- Users may create a Tailscale SSH identity using the host's username without entering or storing a static password. This mode is explicit and intended only for servers running Tailscale SSH over the active tailnet; it must not silently become passwordless authentication for ordinary SSH servers.
- Deleting an identity clears that identity from saved hosts but preserves the host configurations. Deleting a password credential also removes identities that reference it and clears those host assignments. Confirm the impact before deletion.
- First functional release supports password authentication, private-key authentication, and supported hardware-backed credentials.
- Users can generate and import supported SSH keys.
- Recommended generated key types are Ed25519 and RSA 3072-bit. RSA supports 3072–8192-bit configuration in 256-bit increments, with preset size chips synchronized to a numeric field; manual numeric edits clear preset selection. Public-key comments are configurable. Legacy RSA 2048-bit, ECDSA P-256/P-384/P-521, and DSA 1024-bit remain grouped by algorithm in one collapsed legacy dropdown below key options. Selecting a legacy type requires a clear warning and explicit acknowledgement before generation.
- Each independent local app profile has exactly one vault. Vault metadata and Android Keystore wrapping-key aliases are profile-scoped; no credential or key record may be visible across profiles.
- The vault session is an absolute ten-minute lease from successful authentication while the app remains foregrounded. A visible bold countdown appears at the top of each scrollable vault page. Lock immediately on screen-off/device lock, app backgrounding, manual lock, or process death; user activity does not extend the ten-minute lease.
- Password credentials are supported in the vault and are referenced through reusable identities. A host record never stores reusable password material.
- Key protection choices:
  - Android device authentication / Keystore-backed protection where the key type and API support it: convenient and device-bound; hardware backing and exportability must be reported accurately.
  - Separate vault encryption phrase: user-controlled and independent of device unlock, at least 20 Unicode code points, derived with Argon2id, and never stored. Existing phrases below 20 Unicode code points remain accepted only to authenticate the mandatory upgrade flow; vault credential access stays blocked until the phrase is changed.
  - Per-key choice: most flexible; requires clear per-key status and consistent lock policy enforcement.
- Biometric authorization is configurable per key when supported by Android and the underlying key/authenticator. Explain unsupported policies instead of pretending they are active.
- Optional app-level biometric/device authentication is separate from vault unlocking.
- The vault uses the fixed ten-minute foreground lease and immediate screen-off/background/manual lock policy. The single bottom-navigation Vault entry is labelled Unlock while locked; successful authentication opens the vault options hub. Security & access exposes the same session state, timer, manual lock, and passphrase-change flow.
- Rename Settings -> Security audit to **Security**. The Security screen includes vault lock configuration and security posture; Vault -> Security & access contains a route to that same screen.
- Known hosts are managed in Security & access through a dedicated **Known hosts** screen. Render entries as readable wrapped rows/cards, not raw text fields; each entry has a delete control and the title bar has an add action. The underlying storage may use a standard known_hosts-compatible representation.
- Unknown host keys always require a manual decision; approved keys can be remembered. Changed known keys hard-fail until explicitly resolved. Imported trust is visibly distinct from locally verified trust. Locally verified entries receive a green checkmark and stronger visual treatment.
- Hardware/FIDO private keys remain non-exportable. Backups preserve references and explain re-enrollment/reconnection.

## SSH connection behavior

- Support IPv4 and IPv6 and any valid user-selected TCP port.
- Unknown host key approval is explicit. Changed locally verified keys never silently replace.
- Connection timeout and keepalive settings are global, not per-host.
- A connection attempt can be cancelled immediately.
- If an established connection is interrupted by network loss, show a prompt with **Reconnect** and **Disconnect**. Attempt reconnection only after the user chooses Reconnect.
- Authentication defaults to **Automatic**, selecting the strongest mutually supported option first. Users can choose a specific connection/algorithm policy where safe.
- Credential/algorithm compatibility constrains available options. If a credential mandates a specific type or excludes options, disable incompatible choices and explain why.
- Hybrid post-quantum key exchange is preferred first when mutually supported; classical secure algorithms remain available when the peer lacks hybrid support, according to the selected policy. Never silently weaken after an authentication or trust failure.
- Hybrid signatures are a separate capability and release decision from hybrid key exchange.

## Sessions and terminal

- Sessions do not survive app process restarts as restorable entries; no automatic reconnect on app launch.
- Session names are cosmetic and editable by tapping a faded pen icon beside the name.
- Support split panes where the terminal implementation can do so reliably; retain a maximum of two panes unless later product review changes it.
- First functional terminal release supports text selection, copy/paste, and scrollback.
- Choose a sensible bounded default scrollback and make it configurable per app/session policy.
- Keyboard layouts and custom shortcut rows are configurable.
- On network interruption, prompt Reconnect or Disconnect; never reconnect automatically without consent.

## Remote editor, command library, and macros

- Remote editor supports plain text and syntax highlighting for common formats where practical.
- File-size limits are configurable and selected using Pixel 9 family memory/performance as the baseline. Protect against excessive allocation and preserve drafts on failures.
- Remote editing remains limited to existing files; no remote file/directory creation or silent sudo.
- Command-library entries support variables/placeholders. Suggestions and selection insert only; they do not execute automatically.
- Macros can chain multiple previously defined commands/actions in an ordered list, inspired by visual automation builders. Each executable step must be visible and reviewable; dangerous/destructive actions require appropriate confirmation. No hidden or implicit execution.
- Command history defaults to per-host. Settings can select per-host, global, or disabled history. When per-host history is enabled, each host exposes an allow/deny override.

## Backup, restore, and device transfer

- Settings -> **Backups & transfer** is the single entry point for import/export and device transfer.
- Users choose package contents, including host configurations, groups, identities, public keys, private keys/password credentials where exportable, appearance preferences, and relevant app settings.
- If credentials are included, the package must be encrypted with a user-chosen passphrase. Never include plaintext reusable credentials in QR payloads.
- Offer device-to-device transfer and QR/animated QR transfer where practical, using authenticated ephemeral encryption and no cloud dependency.
- Import/restore always requires an explicit strategy (for example add, skip, replace, merge); never silently overwrite.
- Under Import safety, offer **Transfer one host**. User first selects one saved host, then receives the same relevant Include in package choices scoped to that host. One host per transfer operation.
- Host trust may be included, but imported entries remain marked imported and do not become locally verified automatically. Provide an explicit local verification path.
- Keystore/FIDO hardware keys are references only, with instructions to reconnect or re-enroll on the destination device.

## Hardware and cryptography

- YubiKey FIDO2 over USB is the highest-priority hardware integration; add NFC in the same release if the implementation/testing cost is reasonable.
- YubiKey PIV is a distinct capability from FIDO2 and has its own independent integration acceptance-test gate. Keep its capability status `INTEGRATION_PENDING` until a safe implementation and real-card acceptance tests pass; do not conflate protocols or mark it available.
- Support other major/generic authenticators only when maintained, straightforward integration documentation and testability are available. Defer vendor-specific integrations otherwise; see to-do-later.md.
- Prefer strongest mutually supported algorithms by default. UI choices must reflect actual engine, key, server, and authenticator capabilities.
- Hybrid KEX and hybrid signatures are independently negotiated, tested, and reported.

## Diagnostics and privacy

- Provide local diagnostic logs only if they preserve GrapheneOS/Android exploit protections. Redact credentials, private key material, sensitive connection data, and other secrets.
- Offer explicit user-initiated export of diagnostic logs through Android Sharesheet (for example Gmail or Save to File). This exception applies to diagnostics only, not backup/credential transfer.
- Do not weaken platform protections or introduce broad permissions to support diagnostics.

## Navigation

- System back gesture/button and the top-left back arrow must perform the same navigation-stack pop behavior. At a root destination, normal Android back behavior may finish the activity.
- Back navigation must not discard unsaved edits without an appropriate recovery/confirmation policy.

### SSH port forwarding

- Support saved, host-scoped local TCP, remote TCP, and dynamic SOCKS5 forwarding over the currently authenticated SSH transport for each selectable engine.
- Never open a second SSH connection or repeat credential/host-key prompts for forwarding.
- Local and dynamic listeners bind only to device loopback. Remote listeners bind to server-side localhost by default; public binding requires explicit, persisted acknowledgement.
- Dynamic SOCKS5 supports no-auth CONNECT for IPv4, IPv6, and domain names only. Do not advertise BIND or UDP ASSOCIATE.
- Forwarding rules store endpoint configuration only, never credentials. Host deletion cascades to saved rules.
- Explicit Start/Stop controls govern runtime state. All listener and accepted-client resources are owned by the SSH session and must close on stop, disconnect, or session replacement.


### File-transfer scope hold (2026-12-30)

- File-transfer work is paused. Do not implement, integrate, expose, or spend the current SSH milestone on SFTP, FTP, or FTPS.
- Keep the existing archived implementation intact at `archive/pr31-file-transfer-2026-12-29`; do not restore or delete it as part of SSH work.
- Hide file-transfer entry points and previews from normal app navigation. Dormant source may remain for later review, but it must not be reachable or presented as an available feature.
- Resume file-transfer work only after the core SSH milestone is complete and the user explicitly reprioritizes it. This is a scheduling/scope decision, not a rejection of future FTP/FTPS support.
