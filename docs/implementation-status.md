# Implementation Status

This is the source-of-truth status list. Planned or pending items are not represented as working features. “Implemented” describes code presence; it does not imply persistence, security review, runtime integration, or verification.

## User-confirmed runtime evidence (2026-12-24)

The user completed an end-to-end connection to Nexus from the Android app: added SSH App to Tailscale split tunneling, saved the host password in the Vault, created an identity, assigned it to the host, and opened a live SSH shell. This is direct user-reported device validation of the baseline password/identity/cbssh connection path; it does not verify this follow-up branch, other engines, YubiKey hardware, or every device configuration.

## Status summary

| Area | Status | Evidence / limitation |
|---|---|---|
| Native Kotlin / Compose shell | Expanded navigation implemented; verification pending | Four-position navigation, saveable nested routes, nested host-group drill-down with parent-path restoration, host-scoped settings, session preview flows, SFTP preview flows, tunnel preview flows, command-library subroutes, and deeper Settings routes exist. System Back and the top-left arrow share the same guarded stack-pop behavior. CI/device verification must be checked for the current commit. |
| Connections UI | Implemented with local host persistence, Vault identity assignment, and per-host engine choice; verification pending | Hosts store a Vault identity ID and engine ID. New and migrated hosts default to ConnectBot cbssh. Connect from host details opens the interactive shell route. Group hierarchy and membership flows remain local. User-confirmed Nexus connection completed the saved-password/identity/host assignment path. |
| Active sessions UI | Live shell route implemented; session inventory remains preview | A saved host's Connect action establishes an SSH session and streams stdout/stderr into the terminal screen. The user confirmed a successful live connection to Nexus on-device. Active-session history, restoration, and multi-session inventory remain unimplemented. |
| SSH key generation/import | Multi-algorithm generation and configuration implemented; verification pending | SSH Keys supports Ed25519 and configurable RSA 3072–8192-bit generation, preset size chips synchronized to a numeric field, and OpenSSH public-key comments. Ed25519 is fixed-size. RSA 2048, ECDSA P-256/P-384/P-521, and DSA 1024 are grouped in one collapsed legacy algorithm dropdown below key options, with per-algorithm warnings and explicit acknowledgement enforced at the vault API. Actual key size is persisted and displayed. Generated public keys use OpenSSH wire encodings; private-key blobs are AES-256-GCM encrypted with the profile's vault master key. Existing Ed25519 import remains supported. Fingerprints, copy-public-key, identity-reference-safe deletion, and an in-process algorithm-specific signing primitive are present. Unknown future algorithms are skipped individually and cannot be signed by an older app. Legacy encrypted records migrate after the first successful vault unlock. SSH keypairs remain software-generated; Keystore hardware status applies only to the device-authentication key protecting the vault hierarchy. Software-key authentication is consumed by the SSH engine adapters; the YubiKey FIDO2 signer is now wired to cbssh and SSHJ; JSch remains unsupported and fails closed. Real-server verification remains. |
| Vault UI | Expanded workflow implemented; SSH identity authentication integrated experimentally | The single Vault navigation entry reads Unlock while locked and opens the encryption phrase/device-authentication gate; successful authentication from the root Vault route explicitly returns to the vault options hub. Saved identities appear directly below Create identity in a collapsed accordion. New phrases require 20 Unicode code points; existing phrases below 20 Unicode code points can authenticate the mandatory upgrade flow, but all vault credential access remains blocked until the phrase is changed. Passphrase changes re-wrap the existing master key/share with Argon2id and atomic preference rollback. Combined mode keeps a stable device-envelope AAD salt separate from the rotating passphrase KDF salt, preserving existing device envelopes without requiring a second device-auth prompt. The vault has an absolute ten-minute foreground lease, a bold top-right scrolling countdown on vault pages, manual Lock, and immediate screen-off/background/process lock. SSH keys, encrypted passwords, reusable identities with exactly one authentication-method reference (including passwordless Tailscale SSH), FIDO2/PIV external-authenticator references, encrypted known-host records, explicit imported/verified trust states, changed-key rejection/replacement history, and Security & access remain local functional flows. Host editors can select persisted Vault identities; host records store only identity IDs. Deleting an identity clears its saved-host assignments while preserving host records. Deleting a password credential removes dependent identities and clears their host assignments after explicit confirmation. Tailscale SSH is an explicit non-secret identity method that uses the host username without storing a password. Vault setup supports device-authentication-only, passphrase-only, and combined AND protection; combined remains the default. |
| Reserved tools UI | Navigation preview implemented | Reserved opens SFTP, remote files, file details, transfer queue, tunnels, forwarding-rule creation/details, command library, remote editor, and backup destinations. Remote transport, file operations, command execution, and port binding remain unimplemented. |
| Settings navigation | Implemented with preview subroutes | App appearance/navigation, quick keyboard, command library/categories/details/editor, editor, backup, Network, Privacy, Data & storage, and Security routes. Terminal appearance settings are not yet wired to the integrated termlib renderer; the terminal renderer itself is experimental. |
| App themes | Implemented; device verification pending | Twelve named profiles use explicit Material color-role values with Light, Medium, and Dark variants. Unspecified app text inherits the active scheme's onSurface foreground instead of a platform default, including page titles and security metadata. Android 12+ can opt into the actual wallpaper-derived Monet scheme. Custom profiles edit primary, secondary, tertiary, background, and surface roles; accent shades are adjusted for contrast against the profile background, and readable foreground colors are calculated for primary, secondary, tertiary, container, background, surface, and surface-variant roles. Appearance preferences persist in the default profile's local preferences. Palette provenance/attribution review and GrapheneOS device validation remain pending. |
| Navigation themes | Implemented; device verification pending | Standard, Floating glass, and Compact bottom-navigation styles; style selection persists per default profile. The existing Compose BackHandler handles Android system Back gestures/buttons and shares the same guarded stack-pop operation as the app-bar Back arrow. Predictive Back callbacks are enabled in the manifest. |
| Translucence and glow | Implemented; device verification pending | Translucent scaffold, app bar, navigation, and container surfaces blend over an opaque theme background with profile-colored glow. The activity deliberately remains opaque: no cross-app or wallpaper blur/reveal is requested, preserving privacy and predictable window composition. |
| Custom accent | Superseded by custom color profiles | The custom editor now covers primary, secondary, tertiary, background, and surface roles rather than accent alone. |
| Terminal themes | Deferred from current settings flow | Existing terminal-theme preview code is retained but is not linked from Settings; applying theme settings to termlib remains deferred. |
| Quick keyboard | Implemented in shared live terminal; verification pending | App-level saveable visibility setting; two horizontally scrollable key rows; one-shot Ctrl/Alt/Shift modifiers; native termlib special-key and Ctrl+C/D/Z dispatch; shared terminal layout reflows and resizes through the existing PTY callback. Source and unit tests are present on the feature branch. Gradle tests, Android Lint, APK assembly, and device validation have NOT RUN. |
| Command library | Implemented, preview-only | Searchable sample commands; no persistence or terminal insertion/execution. |
| Remote editor | Implemented, preview-only | Local mock surface; no remote reads/writes or syntax engine. |
| Backup and QR transfer | Implemented, preview-only | Selective checklist and explanatory UI; no cryptographic export/import or QR transfer. |
| Security | Implemented, informational | Policy/integration status presentation; not a live device audit. |
| Explicit identity model | Vault credential references integrated experimentally; verification pending | Hosts store one identity ID. Password and software-key credentials are passed to all three SSH adapters; FIDO2 references are wired to cbssh and SSHJ; Tailscale SSH uses the host username and the documented +password compatibility auth flow without storing a password; mwiede/JSch fails closed for FIDO2. No credential or engine fallback is attempted. |
| Host-key trust policy | Encrypted persistence integrated with all three SSH adapters; verification pending | Unknown keys block until the user confirms an independent fingerprint comparison. Imported records remain unverified until confirmed. Changed verified keys are rejected and require the separate replacement flow. Hostname case, default port 22, non-default ports, and bracketed IPv6 identities are normalized centrally so import and live callbacks address the same trust record. |
| Persistent Connections / groups | Single-profile flow with per-host engine persistence implemented; verification pending | SQLite schema/repository and Compose Connections/Groups screens support saved hosts, individual host removal, nested groups, many-to-many membership, explicit host/child-group removal choices, validation, Vault identity selection, and engine selection. Schema v2 adds engine_id with CBSSH as the migration default; schema v3 adds the per-host classical-KEX opt-in, default false. Host records persist identity IDs only; deleting an identity clears its saved-host assignments and keeps the host records. The repository supports host duplication without copying identity/trust; no duplicate action is exposed in the Connections or Groups screens. Only the default profile is provisioned; profile switching, database instrumentation/migration tests, and GrapheneOS runtime verification remain pending. |
| Multi-profile isolation | Vault storage API implemented; app profile switching pending | VaultKeyManager, SshKeyVault, VaultCredentialStore, VaultKnownHostsStore, and VaultSessionRegistry isolate vault metadata, Keystore aliases, encrypted-record AAD, and in-memory sessions by validated profile ID. The existing default-profile key namespace is preserved for migration. The current app UI provisions and opens only the default profile; profile switching and end-to-end isolation for hosts, groups, preferences, and backups remain unimplemented. |
| Encrypted vault / persistence | Implemented local vault core; recovery/security review pending | A random 256-bit vault master key protects SSH private keys, passwords, identity records, external-authenticator references, and known-host records with AES-256-GCM and profile-bound associated data. Device protection uses an Android Keystore AES key requiring fresh device authentication, preferring StrongBox and reporting the actual Keystore security tier. Passphrase protection uses Argon2id v1 (fixed 64 MiB, 3 iterations, one lane); combined mode cryptographically requires both device authentication and passphrase. The master key is held only in a ten-minute absolute foreground in-memory session, cleared on expiry, screen-off/device lock, app background, manual lock, and process death. Existing v1 SSH-key records migrate independently after unlock: a damaged legacy record is preserved and reported by label without blocking access to unrelated vault records, and the legacy Keystore alias remains until every supported record is migrated. Failed SharedPreferences commits restore prior in-memory preference state. Session expiry schedules master-key clearing at the ten-minute lease deadline even when no vault screen is polling; lease generations prevent stale expiry tasks from clearing a replacement session. Document-picker URI state is held above the vault gate and key import resumes only after reauthentication. Unsaved password, identity, external-reference, and known-host form edits require confirmation before system/app-bar Back navigation. Known-host confirmation is bound to the exact submitted tuple, and known-host read/modify/write operations serialize under the session/store lock order. The app blocks screenshots/screen recording while vault screens are open. Vault migration is one-way: older app builds do not understand master-key-encrypted v2 key records or the updated identity deletion and password-cascade behavior, so downgrading to a pre-vault build against upgraded app data is unsupported. Preserve independent copies of important keys before migration; an APK rollback is not a recovery plan. Encrypted backup/restore, profile-switching UI, per-key additional authentication, hardware signing, and independent security review remain outstanding. |
| SSH transport | Three interactive engine adapters implemented experimentally | Per-host ConnectBot cbssh (default), SSHJ, and mwiede/JSch selections persist in SQLite. All three support password, Tailscale SSH's explicit username-only compatibility flow, and Vault software-key authentication, strict host-key callbacks, and interactive shell streams. Hybrid ML-KEM KEX is required by default: cbssh/SSHJ are restricted to ML-KEM, and JSch refuses connection unless the per-host classical-KEX compatibility opt-in is enabled. SSHJ/JSch blocking operations now run off the UI thread and disconnect their transport on coroutine cancellation. cbssh's internal handshake timeout is disabled while interactive host-key approval is pending; SSHJ and JSch avoid applying socket read timeouts across the interactive trust prompt. Terminal write/resize failures now surface as connection loss and close the session rather than escaping into the Compose scope. cbssh and SSHJ invoke the YubiKey FIDO2 USB/NFC signer; JSch does not support this app signer and fails closed. No automatic engine or credential fallback. Build and server interoperability tests remain pending. |
| Terminal renderer | ConnectBot termlib/libvterm integrated experimentally | The terminal route renders raw SSH bytes through the Compose VT/ANSI emulator, forwards keyboard bytes to the shell, and forwards terminal resize events to the PTY. Android uses adjustResize/IME insets; while the keyboard is visible, the app bar and non-terminal header/status text are hidden so the terminal expands into the reclaimed space, and those controls return when the keyboard closes. Scrollback, text selection, and touch keyboard are provided by termlib. Terminal I/O failures are contained and active sessions are closed when their terminal owner is disposed. Explicit disconnect cleanup survives immediate route navigation, and a session returned during coroutine cancellation is closed until ownership is transferred. Native ABI packaging and real-device/full-screen TUI acceptance remain pending. |
| YubiKey FIDO2 USB/NFC | cbssh authentication bridge implemented; hardware acceptance pending | YubiKit 3.3.0 USB-HID/NFC-APDU enrollment and signer are connected to cbssh AuthHandler and SSHJ 0.50.0's SecurityKeySigner SPI. The SSHJ bridge passes original SSH data to the CTAP2 signer and validates credential handle, application, algorithm, user-presence/user-verification flags, and signature framing. Cancelling authentication disconnects SSHJ and cancels the active CTAP2 operation. Connection flow asks for USB/NFC and, when required, a PIN for each signature. JSch does not support this app signer and fails closed without fallback. Real-key/server/device acceptance remains required. |
| YubiKey PIV | Integration pending | Separate smart-card capability with its own independent integration acceptance-test gate; not equivalent to FIDO2 and not implemented or available. |
| Hybrid KEX / hybrid signatures | ML-KEM KEX enforcement implemented experimentally; hybrid signatures pending | cbssh and SSHJ offer only ML-KEM when the secure default is active; JSch refuses that mode and requires the explicit per-host classical compatibility opt-in. Negotiated algorithm evidence is not yet available. Hybrid ML-DSA signatures remain unimplemented. |
| Encrypted backup / QR transfer | Planned | No reviewed wire format, crypto protocol, or import/export implementation. |

## CI workflow

- Android GitHub Actions CI is manual-dispatch-only; maintainers must select the exact branch to verify. It does not run automatically on pushes or pull requests. CircleCI Android CI is restricted to `main`. Both use the checked-in Gradle Wrapper; confirm artifact availability and test results from the specific run.
- The separate GitHub Actions CodeQL workflow runs automatically on pushes to `main`, pull requests targeting `main`, and a weekly schedule. It builds the app for Kotlin/Java security analysis only; it does not produce or upload an APK. This is the explicitly permitted automatic GitHub Actions exception to the Android CI quota restriction.
- The CircleCI Android SDK installation targets API 37.2 and build tools 36.0.0. A successful Android CI run on the relevant commit is still required; configuration alone is not evidence of a passing build.

## Vault assignment recovery verification

- Identity and dependent-password deletion use a shared coordinator around the SQLite deletion journal and Vault commit. A failed Vault operation restores assignments for identities that still exist; if recovery itself cannot complete, the durable journal is retained for the next unlock.
- Saving a host with an explicit null identity removes that host's pending journal rows in the same SQLite transaction, so later recovery cannot undo the user's newer choice.
- Unlock-time recovery invalidates older host-list reads and reloads the current host list and selected-host model after the database transaction. Recovery errors are shown in a retryable dialog instead of being hidden in terminal state.
- Robolectric-backed tests cover schema v1-v3 upgrades to v3 with the additive journal and write-guard tables, preservation of host identity links, process-reopen recovery, surviving-identity recovery after unrelated host edits, explicit assignment changes, deleted identities, profile isolation, concurrent reassignment, failed journal writes, and simulated Vault commit failure. Test source is present; execution remains pending.

## Runtime limitations

- Saved host records and group relationships persist in SQLite. Appearance and other preview settings that have not been persisted remain in-memory and reset when the process is recreated.
- SSH key metadata and encrypted private-key records are stored locally. SSH connections start only after an explicit Connect action and require a selected Vault identity. Credential arrays and FIDO2 handles are cleared after authentication; library-internal and immutable password copies cannot be guaranteed zeroized. The terminal uses ConnectBot termlib/libvterm for VT/ANSI rendering; native ABI packaging and real-device terminal acceptance remain pending. No automatic reconnect occurs.
- The host-trust and authentication boundaries are now called by all three adapters, but must still pass negative-path and server interoperability tests.
- Build/CI/device claims must be based on the actual commit's latest workflow result. The README lists expected commands, not proof that they passed.
- No GrapheneOS device verification should be claimed without a recorded device/API version and test result.

## Current priority order

1. Build, lint, and unit-test all three SSH adapters; verify host-key and authentication failure paths against local test servers.
2. Validate termlib native ABI packaging, terminal keyboard mapping, PTY resize, and full-screen TUI behavior on supported Android devices.
3. Verify YubiKey FIDO2 USB/NFC with real authenticators and OpenSSH servers on cbssh and SSHJ; JSch remains explicitly unsupported and fails closed.
4. Verify negotiated algorithms against the per-host policy; JSch remains a compatibility engine without hybrid KEX/FIDO2 and requires the explicit classical-KEX opt-in.
5. Continue encrypted vault recovery/backup, remote editor, commands/macros, encrypted backup/transfer, and diagnostics. PIV remains separately tracked as integration pending; it is not implemented or available, and real-card acceptance remains outstanding.

The order may change only for a documented dependency or evidence-based reason; it does not justify weakening security gates.

## Documentation links

- Confirmed behavior: [product-requirements.md](product-requirements.md)
- Decision history: [decision-log.md](decision-log.md)
- Deferred work: [to-do-later.md](to-do-later.md)
- Architecture: [architecture.md](architecture.md)
- Multi-engine and terminal integration: [multi-engine-terminal-integration.md](multi-engine-terminal-integration.md)


### Vault deletion recovery and compatibility amendment (2026-12-27)

- SQLite schema v4 adds a durable identity-assignment deletion journal. The journal and host unassignment are committed in one SQLite transaction before the Vault delete; after the Vault commit, the journal is removed.
- If deletion fails, the app restores assignments only for identities still present in the Vault. If the process stops mid-operation, recovery runs after the Vault unlock: surviving identities regain still-unassigned host links, while successfully deleted identities remain unassigned. Recovery is idempotent.
- Unit-test source covers the guard that prevents restoring assignments for identities that no longer exist. Android build, migration, process-death, and runtime tests remain unrun.
- Compatibility: builds predating the `TAILSCALE_SSH` identity kind cannot safely read a Vault containing that new kind. Do not roll back to such a build while a Tailscale SSH identity remains saved; use a compatible build to remove those identities first. This is a forward-compatibility constraint, not a claim that the Vault can migrate backward.


## PR #30 recovery journal rollback compatibility correction (2026-12-28)

- The recovery journal is an additive table created idempotently from ConnectionsDatabase.onOpen; the database user_version remains 3. This supersedes the earlier PR #30 implementation-status text describing a schema v4 bump.
- Already-installed schema-v3 clients can open the database and ignore the extra table rather than triggering their missing onDowngrade handler.
- If a current build opens a v4 development database and downgrades to v3, it clears only journal and guard rows before SQLiteOpenHelper updates the version; host/group/membership data and schema columns are retained.
- A regression test emulates a historical v3 SQLiteOpenHelper with no onDowngrade override and verifies it opens the database after the additive table is present.
- reloadHosts() now reports whether the request generation actually published. Vault recovery reconciles selected-host state only after successful publication; superseded refreshes are surfaced as retryable errors.
- CircleCI is intentionally main-only, so no PR-branch Android build result is expected. The Android GitHub Actions `workflow_dispatch` workflow remains the manual route for PR-head build/test verification. The separate CodeQL workflow runs automatically on pushes, pull requests, and its weekly schedule, but does not replace Android build/test verification.


## Legacy-client journal invalidation guard (PR #30, 2026-12-28)

- Added idempotent SQLite triggers on host UPDATE, INSERT, and DELETE. All unguarded legacy host updates invalidate pending snapshots and proceed, including NULL-over-NULL saves; host inserts/deletes also invalidate corresponding rows.
- The identity-deletion transaction inserts a per-host write-guard row before its own assignment-clearing UPDATE and removes it before commit. The trigger skips only that guarded internal update; a later legacy save invalidates the snapshot.
- The guard table and triggers are additive and created in onOpen without changing SQLite user_version 3.
- Added separate Robolectric regressions for legacy assignment-changing updates invalidating before recovery, legacy NULL-over-NULL writes invalidating the snapshot while allowing the save to proceed, current-app unrelated edits preserving recovery, and deleted identities never being restored.
- A standalone SQLite smoke test of the trigger/guard sequence passed. Gradle/Robolectric execution and CircleCI verification remain outstanding.


## PR #30 recovery journal index and edit semantics (2026-12-29)

- Added the idempotent composite index `(profile_id, host_id)` for journal lookups/deletes in the database open path, including existing schema-v3 databases.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7d2603141ce67309021eb22719d5ad9eaf4fe7996c6c054bbc4f95ef9a5d9467 -->

- On open, the app replaces the host UPDATE trigger and removes the obsolete trigger that blocked legacy saves, in one SQLite transaction. A legacy v3 client cannot distinguish an explicit NULL-over-NULL clear from a name-only full-row save, so an unguarded legacy update proceeds and invalidates pending recovery for that host. Current-app edits with an untouched identity selector use the per-host write guard and preserve pending recovery.

<!-- /coderabbit-ai-generated:v1 -->
- Current host saves retire a pending snapshot only when the identity changes or the user explicitly changes the identity selector, including an explicit No identity choice when the host is already unassigned.
- Robolectric regression source covers current-app name-only edits preserving recovery, historical v3 NULL-over-NULL saves invalidating recovery while preserving the saved host edit, assignment-changing legacy writes invalidating before recovery, replacement of a retained old trigger, stale drafts preserving recovered assignments, and deleted-identity recovery. Android Gradle/Robolectric execution remains unverified.


## PR #31 file-transfer work hidden pending validation (2026-12-29)

- The unfinished SFTP/FTPS/legacy FTP implementation has been moved off the active PR branch. It is preserved unchanged at `archive/pr31-file-transfer-2026-12-29`, commit `e8c232ba0e5cac65a13f8825d1e4c2885b9114ef`.
- The PR branch contains only this status documentation change relative to `main`; no transfer implementation code is included in the active diff.
- The archived implementation has not passed Android Gradle compilation, Robolectric/unit tests, lint, APK assembly, physical-device acceptance, controlled FTPS interoperability, or live SFTP interoperability across cbssh, SSHJ, and JSch.
- Do not restore the archived code until the complete validation matrix has passed. Android GitHub Actions CI requires manual dispatch for the exact branch being verified; CircleCI Android CI is restricted to `main`. Neither description implies automatic Android checks on pull requests or pushes. This does not replace the required OpenSSH interoperability and device acceptance.

## SSH port forwarding (PR #32)

- Adds saved, host-scoped local TCP, remote TCP, and dynamic SOCKS5 CONNECT forwarding rules. Rules store endpoint metadata only; credentials remain owned by the existing SSH/Vault connection flow.
- Local TCP and SOCKS5 listeners are restricted to device loopback. Remote listeners default to server-side localhost; binding to `0.0.0.0` requires an explicit saved acknowledgement.
- All three selectable engines (cbssh, SSHJ, and mwiede/JSch) expose forwarding through the already authenticated interactive session. No second SSH connection or authentication fallback is used.
- Listeners and accepted sockets are owned by the interactive session and are closed on stop, disconnect, or session replacement. SOCKS5 offers no-auth CONNECT for IPv4, IPv6, and domain destinations; BIND and UDP ASSOCIATE are not supported.
- **Verification limitation:** source-level unit tests are added, but Android Gradle compilation, unit/Robolectric execution, lint, APK assembly, live OpenSSH interoperability for all three engines, and physical-device acceptance remain unverified. Do not treat this implementation as release-verified until those checks are recorded.

### PR #32 forwarding integration and lifecycle completion work (2026-12-29)

- Added embedded Apache MINA SSHD interoperability tests for all three client engines. The test transfers real payloads through local TCP, remote TCP, and SOCKS5 CONNECT; covers concurrent local clients, explicit host-key rejection, and cleanup of active local/dynamic/remote listeners when the SSH session closes.
- Added test-only dependency <code>org.apache.sshd:sshd-core:2.21.0</code>. OSV returned no known advisories for this exact package/version query; that is not proof of absence of vulnerabilities.
- Hardened cancellation cleanup for a local listener created immediately before coroutine cancellation, remote bind operations interrupted in SSHJ/JSch, and handles returned after the SSH session has already closed.
- Listener stop now closes accepted sockets and waits for relay child jobs to release their SSH channels before returning.
- Prevented duplicate forwarding starts, stale host rule refreshes, and a saved-host deletion from leaving its active SSH session/forwarders alive.
- Added edit/update support for saved forwarding rules and a host-selection path from the global Tunnels page.
- Added tests for updating persisted rule identity and for waiting on all accepted relays during listener stop.
- **Not executed:** Android Gradle compile, unit/Robolectric tests, lint, APK assembly, embedded SSHD integration test, live OpenSSH interoperability, and physical-device acceptance. Source additions are not execution evidence.
- Run the embedded integration test with <code>./gradlew :app:testDebugUnitTest --tests "com.surnameservers.ssh.ssh.PortForwardingEngineIntegrationTest"</code>. Then run the same matrix against real OpenSSH and complete device acceptance. Android GitHub Actions produces debug APK artifacts only when manually dispatched against the intended branch; CircleCI Android CI is restricted to `main`. Verify the actual artifact and tested commit from each successful run.

### PR #32 integration-test expansion (2026-12-29)

- Extended the embedded SSHD test matrix for cbssh, SSHJ, and mwiede/JSch to verify TCP half-close: after the forwarded client shuts down its write side, the destination sends a final trailer that must still reach the client.
- Added SOCKS5 domain-form CONNECT interoperability in addition to IPv4-form CONNECT.
- Added a rejecting SSH server configuration and tests that each engine surfaces direct-tcpip refusal and rejects remote-listen requests when server forwarding policy denies them.
- Added unexpected SSH-server-disconnect coverage. The test collects the terminal output stream, starts local/dynamic/remote listeners, forcibly stops the server, and waits for every session-owned listener to become inactive.
- These tests are committed but have **not** been executed. Android Gradle compilation, unit/Robolectric tests, lint, APK assembly, live OpenSSH interoperability, and physical-device acceptance remain unverified.

### PR #32 direct-channel and intentional-stop cleanup corrections (2026-12-29)

- SSHJ and mwiede/JSch direct-tcpip channel creation/open now sits inside the guaranteed cleanup scope. A server-refused channel or failed channel-open no longer skips the final cleanup that closes the partially opened channel.
- Accepted-client relay exceptions caused by deliberate listener Stop/session teardown no longer populate the user's forwarding error state. Real per-client failures while the listener remains active continue to be surfaced.
- The listener-stop regression test now deliberately throws from a relay as its accepted socket is closed, and asserts all accepted relays finish with no spurious error.
- Source and regression-test changes are committed; Android Gradle compilation and execution remain unverified.

### PR #32 CodeRabbit review corrections (2026-12-29)

- Destination host validation now uses the existing syntax-only DNS/IPv4/IPv6 validator and performs no DNS lookup. Added malformed-host and valid-literal test cases.
- Repository save now distinguishes a blank-ID creation from a nonblank-ID update. A stale editor cannot recreate a rule deleted elsewhere; tests cover stale update rejection and distinct IDs for two deliberate create operations.
- Reworked the forwarding page into one scrolling LazyColumn so the editor and saved rules share the same scroll surface. Save is serialized with a synchronous saving flag; inputs and conflicting actions are disabled until completion, and failed saves preserve the draft.
- Rule deletion is marked pending synchronously; Start/Edit/Delete are disabled until database deletion and refresh finish. If the edited rule disappears, its editor state is cleared.
- SshApp tracks pending Stop IDs, blocks conflicting starts, and removes a handle only if the map still contains the exact handle captured by that Stop.
- SSHJ direct-tcpip channels are now constructed unopened and opened exactly once inside the cancellable cleanup scope.
- JSch remote-forward destination sockets now use a tracked socket factory. Closing the SSH channel's output stream performs TCP shutdownOutput rather than closing the whole socket, preserving the destination's response after SSH EOF. Individual Stop closes accepted destination sockets.
- SSHJ remote forwarding now uses an app-owned ConnectListener that tracks accepted channels and sockets. Individual Stop cancels the remote listener, closes all accepted resources, and waits for their monitor threads to finish.
- Expanded embedded integration test source checks that forwarding denial does not kill the terminal session, and that individual Stop closes accepted local, SOCKS5, and remote client sockets for all three engines.
- The repository includes a Gradle Wrapper; use `./gradlew` for reproducible local and CI builds.
- **Not executed:** all newly authored tests, Android Gradle compilation, Robolectric/unit tests, lint, APK assembly, real OpenSSH interoperability, and physical-device acceptance remain unverified. Session-close/disconnect integration assertions currently verify handle inactivity; listener-port release after a dead transport still needs runtime acceptance.

### JSch accepted-channel Stop completion (2026-12-29)

- The tracked JSch remote-forward socket now wraps the destination input stream and waits for JSch to close that stream after the accepted channel exits. Individual Stop closes all registered destination sockets and waits up to five seconds for their channel stream teardown before returning. Normal JSch channel teardown also removes the socket from the per-rule tracking set.
- Socket registration still happens before the blocking destination connect, so Stop can interrupt an in-progress accepted connection.
- This is source-level lifecycle hardening; integration tests and Android compilation remain unexecuted.


- PR #32 continues on <code>feature/ssh-port-forwarding</code>. As of 2026-12-30, its source head is recorded by GitHub; the PR remains open, draft, mergeable, and unmerged. Android build/test execution remains unverified.

### PR #32 post-review lifecycle and UI corrections (2026-12-29)

- Forwarding-rule Save, Start, Edit, and Delete handlers now guard synchronously against conflicting operations, including taps that arrive before Compose recomposes disabled controls. Rule deletion is serialized; it invalidates older refresh generations, removes the deleted rule from the visible list immediately after the database delete succeeds, and keeps it unavailable if the subsequent refresh fails. Stale refresh jobs cannot restore deleted rows or leave the loading indicator stuck.
- The global Tunnels page now receives the same pending-Stop IDs as the host-scoped page.
- JSch remote-forward cleanup signals completion only after the underlying destination socket has closed. The individual-Stop integration assertion now requires accepted sockets to be at EOF when Stop returns, with a bounded read timeout.
- Forwarding-denial integration coverage now uses a reachable echo destination, maintains one output collector for the full SSH session, checks that failures identify forwarding denial, and completes terminal round-trips on that same session after both direct-tcpip and remote-listen refusal.
- **Not executed:** Android Gradle compilation, the integration and Robolectric/unit tests, lint, APK assembly, real OpenSSH interoperability, and physical-device acceptance. These are source changes and stronger assertions, not passing execution results.
- PR #32 remains open, draft, mergeable, and unmerged. All 12 existing inline review threads are resolved. GitHub PR metadata is the source of truth for the current branch head and ahead/behind counts. No Android build/test result is claimed; absence of a reported status or manual workflow run is not a passing build.


## File-transfer work paused by user direction (2026-12-30)

- SFTP, FTP, and FTPS are explicitly deferred while core SSH functionality is completed. Do not spend current implementation effort on file-transfer transports, transfer queues, or related UI.
- The existing unfinished SFTP/FTPS/legacy FTP work remains preserved on `archive/pr31-file-transfer-2026-12-29`; it is not restored into the active SSH branch and is not part of the app's active runtime.
- The SFTP navigation entry is hidden from the Reserved tools screen. Dormant route/preview code remains only to avoid unnecessarily deleting preserved work and saved-route compatibility; it is not an available feature.
- This is a temporary scope hold, not a permanent rejection of FTP/FTPS. Revisit only after the core SSH milestone is complete and the user reprioritizes it.
