# Decision Log — Questions and Answers

This log records the product and engineering questions that have been raised in planning and the user's answers. It is a decision record, not a claim of implementation. Dates refer to the project planning record as of 2026-12-18. If a decision changes, add a dated amendment rather than silently rewriting history.

## 1. Product identity and platform

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| What kind of app are we building? | A polished, security-first native SSH client for daily administration. | Prioritize reliable SSH, host management, terminal, credential custody, and security before optional adjacent tools. |
| Which platform and language? | Native Android, Kotlin, Jetpack Compose. | Avoid a cross-platform UI stack; use Android APIs at narrow platform boundaries. |
| What is the target device family? | GrapheneOS, primarily Pixel 9 family and newer. | Test on supported GrapheneOS devices; do not assume all Android APIs or hardware capabilities are identical. |
| Is GrapheneOS the app name? | No. The app cannot use “GrapheneOS” in its consumer-facing name. | GrapheneOS is the target platform, not an approved product brand. |
| What is the company/publisher identity? | surNameServers. | Use as company/publisher identity; the consumer-facing application name is SSH. |
| Which app name should be used? | Initially undecided; superseded by the 2026-12-18 user-approved name **SSH** and application ID `com.surnameservers.ssh`. | See the dated identity amendment below. GrapheneOS remains the target platform, not the product brand. |
| What should happen on first launch? | Open directly to Connections; no onboarding, popups, Home tab, or dashboard. | Initial navigation root is Connections. |
| Is an account or cloud sync required? | No. Local-first; no mandatory account/cloud sync/telemetry/ads/tracking. | Local data is the source of truth; no unrelated network endpoints. |
| Initial distribution? | GitHub initially; other distribution channels undecided. | Do not create Play Store, signing, or release-channel commitments without a later decision. |

## 2. Navigation, profiles, connections, and groups

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| What are the main destinations? | Four-position bottom navigation: Connections, Active, a reserved third position, Vault. | Keep the reserved slot unused until a feature is explicitly selected. |
| Should there be a Home/dashboard? | No. | Do not add a server overview dashboard or Home tab. |
| How many addresses/ports/profiles per host? | Exactly one address, one SSH port, and one connection profile per host. | Do not implement alternate endpoint lists on a host record. |
| Can hosts belong to multiple groups? | Yes; groups can also be nested. | Model host-to-group membership as many-to-many and group hierarchy separately. |
| What happens when a group is deleted? | Ask what to do with members/descendants; never silently delete hosts. | Require explicit deletion/move/ungroup handling; preserve host records unless user chooses otherwise. |
| Can hosts be duplicated? | Yes, but secrets must not be duplicated and trust must not be silently inherited. | Duplicate configuration separately from credential and trust state. |
| Can profiles be multiple? | Multiple independent local profiles are preferred if architecture supports them safely. | Isolation must cover hosts, groups, preferences, vault records, trust, and backup scope. If it cannot be done safely in the initial architecture, defer and document it. |
| What validation is required? | Validate host labels, DNS/IP including IPv4/IPv6, usernames, and ports. | Reject malformed values before persistence or connection attempts. |
| Where do secrets live? | Not in host configuration records. | Host data references an identity; credential material belongs to the vault/security boundary. |

## 3. Identities, credentials, keys, and vault

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Can an identity be reused? | Yes, across multiple hosts. | Identity is a reusable named object referenced by hosts. |
| How many credentials per identity? | Exactly one explicit credential reference. | No credential roulette, sequential tries, or silent fallback. |
| What authentication types are required first? | Password, private-key, and supported hardware-backed credentials. | Each path must be explicitly implemented and tested; no feature claim before then. |
| Can users generate/import keys? | Yes, supported key types only. | The UI must reflect actual engine and platform support. |
| Default classical SSH user-auth key? | Ed25519, where supported by the selected engine and peer. | Do not confuse user-authentication key algorithms with KEX algorithms. |
| How should keys be protected? | Offer device-auth/Keystore where supported, separate vault passphrase, or per-key choice. | Explain convenience, device binding, exportability, hardware backing, and management tradeoffs. |
| Is biometric authorization mandatory? | Configurable per key where supported by Android/API/key/authenticator. | Distinguish app-level lock, vault unlock, Keystore authorization, and external key touch/PIN. |
| Can hardware/FIDO keys be backed up as private keys? | No. Preserve references and explain re-enrollment/reconnection. | Never claim hardware private-key export. |
| Where are known hosts managed? | Vault → Security & access → Known hosts. Settings → Security and Vault → Security & access route to the same Security state. | One canonical Security screen/state; known-host entries use readable wrapped cards/rows, with delete and add actions. |
| How is trust displayed? | Locally verified entries receive a green checkmark and stronger visual distinction; imported trust is visually distinct. | Import must never promote trust to locally verified. |
| What if a server key changes? | Hard fail until the user explicitly resolves it. | No automatic replacement or silent trust reset. |

## 4. SSH connection and cryptographic behavior

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Which IP families and ports? | IPv4 and IPv6; any valid user-selected SSH TCP port. | No hard-coded port 22 assumption. |
| Who approves an unknown host key? | The user, manually. | Never accept on first use silently. |
| What if an established key changes? | Fail closed until explicit resolution. | A changed key is not treated as a routine prompt to overwrite. |
| Are timeout and keepalive per-host? | No, global settings only. | Do not add per-host overrides without a new decision. |
| Can a connection attempt be cancelled? | Yes, immediately. | Cancellation must propagate to socket, handshake, and authentication work. |
| What happens after network loss? | Prompt with Reconnect and Disconnect; reconnect only after user chooses Reconnect. | No background/automatic reconnect. |
| What is the default algorithm policy? | Automatic: strongest mutually supported option first. | Capability-driven negotiation; UI cannot offer unsupported options. |
| What if a credential is incompatible with an algorithm? | Disable incompatible choices and explain why. | Credential constraints must be visible, not discovered only through opaque failure. |
| How should hybrid post-quantum KEX behave? | Prefer it when mutually supported; secure classical options remain when peer lacks hybrid support according to policy. | Downgrade policy must be explicit; never weaken after trust/authentication failure. |
| Are hybrid signatures the same as hybrid KEX? | No, separate capabilities and decisions. | Test and report independently. |
| Which engine is approved? | No production engine is approved yet; candidate evaluation is documented separately. | Do not treat a proof-of-concept candidate as production-ready. |

## 5. Sessions and terminal

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Should sessions restore after app restart? | No restorable session entries after restart; no auto-reconnect on launch. | Do not implement saved live-session restoration. This supersedes older exploratory wording in goals.md. |
| Can a live session survive rotation? | Preserve active session state through normal configuration changes where feasible; do not reconnect or recreate the SSH session merely due to rotation. | Separate in-process session lifecycle from process-restart restoration. |
| Can session names change? | Yes, cosmetic rename using a faded pen icon beside the name. | Rename does not alter host identity or remote state. |
| How many split panes? | Up to two, only if reliable. | Two is a hard product maximum for the initial design. |
| What terminal features are first-release requirements? | Text selection, copy/paste, and scrollback. | These are acceptance criteria for the terminal milestone. |
| How much scrollback? | Sensible bounded default, configurable. | Prevent unbounded memory growth. |
| Keyboard customization? | Configurable layouts and shortcut rows. | Do not infer hardware keyboard capabilities; allow user configuration. |
| What happens on interruption? | Explicit Reconnect/Disconnect prompt. | No automatic reconnect. |

## 6. Remote editor, commands, and macros

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Is the editor a full IDE? | No, lightweight remote configuration editor. | Use practical syntax highlighting, not a full language-server platform. |
| Which files may be edited? | Existing remote files only. No remote file/directory creation. | No implicit create-on-save behavior. |
| Is sudo automatic? | No. Never silently retry or elevate. | Explicit user invocation only; preserve drafts on permission failure. |
| What happens when selecting a command suggestion? | Insert/pre-type only; never autoexecute. | UI must visually distinguish insertion from execution. |
| What are macros? | Ordered chains of previously defined commands/actions; each step visible and reviewable. | No hidden execution; destructive actions require confirmation. |
| How is history scoped? | Per-host by default; configurable per-host/global/disabled, with per-host allow/deny override when per-host is selected. | Respect both global mode and host override. |
| Editor file-size limits? | Configurable and based on Pixel 9-family performance/memory testing. | Protect allocations and preserve drafts. Exact thresholds remain an engineering decision backed by measurement. |

## 7. Backup, import, and device transfer

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Where is backup UI? | Settings → Backups & transfer is the single entry point. | Avoid duplicate import/export settings surfaces. |
| Can backup contents be selected? | Yes: hosts, groups, identities, public keys, exportable private keys/password credentials, appearance/settings, and other relevant data. | Explicit per-category selection and clear exclusions. |
| How are credentials protected? | If included, encrypt package with user-chosen passphrase. | Never write plaintext reusable credentials to package or QR. |
| QR transfer? | Device-to-device and QR/animated QR where practical, using authenticated ephemeral encryption without cloud. | Cryptographic protocol must be independently reviewed; QR is a transport, not encryption. |
| What import conflict behavior? | Explicit add/skip/replace/merge; never silent overwrite. | Preview and conflict resolution before applying. |
| Can one host be transferred alone? | Yes, a Transfer one host flow: select one saved host, then show relevant include options scoped to that host; one host per operation. | Reuse package options but scope the selection to one host. |
| Does imported trust become verified? | No. Imported trust remains visually distinct until explicit local verification. | Never silently elevate trust on restore. |
| Can Android Sharesheet be used for backups? | No. Backup/credential transfer is not shared to third-party apps. | Diagnostic log export is a narrow exception only, via explicit user-initiated Sharesheet action. |

## 8. Hardware, privacy, diagnostics, and navigation

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Which hardware key first? | YubiKey FIDO2 USB is highest priority; NFC in same release if reasonable. | Verify transport, touch, PIN, UV, and algorithm support on real hardware. |
| Which Android FIDO2 SDK? | YubiKit Android 3.3.0 `android` and `fido` modules, using raw CTAP2 APIs. | Apache-2.0 SDK supports USB and NFC; the app owns the OpenSSH `ssh:` RP ID, credential storage, and signature-wire mapping. Do not use the high-level WebAuthn UI for SSH security keys. |
| Is PIV equivalent to FIDO2? | No. PIV is a separate capability with its own independent integration acceptance-test gate. | Keep it `INTEGRATION_PENDING` until its own implementation and real-card acceptance tests pass; do not infer PIV support from FIDO2. |
| Other authenticators? | Add only where maintained docs, straightforward integration, and testability exist. | Vendor integrations otherwise go to to-do-later. |
| Are diagnostic logs allowed? | Local only if platform protections are preserved and secrets/sensitive connection data are redacted. | No third-party telemetry or automatic upload. |
| Can logs be exported? | User-initiated Android Sharesheet export (e.g. Save to File/Gmail) is allowed for diagnostics only. | Does not relax the no-Sharesheet backup/credential-transfer rule. |
| What permissions are acceptable? | Only narrow permissions required by implemented features; preserve Android/GrapheneOS protections. | No root, broad storage, accessibility, overlays, or unrelated access. |
| How should system back work? | System back gesture/button and top-left arrow pop the same in-app stack; at root, normal Android back may finish the activity. | Back must not silently discard unsaved edits; recovery/confirmation policy is required. |
| How is Security reached? | Settings → Security and Vault → Security & access both route to one Security screen/state. | Avoid duplicate or divergent security settings. |

## 9. Engineering and workflow decisions

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| What UI architecture? | Native Compose with unidirectional state flow, immutable UI state, lifecycle-aware collection. | Keep screens declarative and I/O outside composables. |
| How many Gradle modules initially? | One Android app module with package-by-feature organization. | Split only when stable boundaries or measurable build/test/security benefits justify it. |
| What is the dependency direction? | UI → state holders/use cases → repositories/interfaces; SSH/security/platform adapters behind narrow contracts. | UI never handles raw secrets or sockets directly. |
| What is the PR policy? | All changes on branches and PRs; no direct main changes. | Every change reviewable and test-backed. |
| Can an agent merge a PR? | No, not without explicit user authorization. | PR creation does not imply merge permission. |
| How should multiple AI agents work? | Parallelize independent read-only research/review or isolated files; one owner per write surface; coordinator verifies integration. | Prevent conflicting edits and unsupported claims. |
| What does “done” mean? | Acceptance criteria mapped to fresh tests/build/device evidence; untested behavior marked unverified. | Code presence or agent summary is not verification. |
| Is repository licensing settled? | No license has been selected. | Do not assume third-party reuse rights or advertise open-source status. |

## 10. Open decisions — do not invent answers

The following require research, implementation evidence, or a future user decision:
- Trademark/store/domain availability for the selected SSH brand.
- Production SSH engine and its verified protocol/algorithm matrix.
- Terminal renderer and accessibility/IME behavior.
- Persistence library, schema, migrations, and multi-profile implementation plan.
- Vault encryption/key hierarchy and passphrase KDF parameters.
- Real-device FIDO2 USB/NFC acceptance matrix and production SSH engine wiring.
- Hybrid KEX implementation and separate hybrid-signature support.
- QR transfer wire protocol, threat model, and cryptographic review.
- Exact file-size defaults and performance budgets.
- Final provenance, attribution, and license review for the named app color profiles.
- PIV, Mosh, SFTP, and other deferred scope.
- Distribution signing/release process and repository license.

For each new material decision, record: date, question, answer, rationale, alternatives considered, security/compatibility impact, verification plan, and whether the decision is final or provisional.


## 11. Engineering implementation amendments — 2026-12-18

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| What persistence mechanism should back the first Connections milestone? | Use Android's platform `SQLiteOpenHelper` behind an application-owned repository; do not add an ORM dependency for this first schema. | The initial model is relational (profiles, hosts, nested groups, and many-to-many memberships). Platform SQLite provides transactions, foreign keys, and explicit schema versioning without adding an external runtime dependency or manifest behavior. Schema changes must use additive, reviewed migrations; never drop saved user data. The first release seeds only the default profile, and profile switching remains unimplemented until isolation is complete. |


## 12. Decision amendment — application identity (2026-12-18)

The user explicitly approved the consumer-facing application name **SSH**, Android namespace `com.surnameservers.ssh`, and application ID `com.surnameservers.ssh`. Kotlin package paths use `com/surnameservers/ssh/`; the application entry point and Compose theme are named `SshApp` and `SshTheme`. The Gradle project name and Android launcher label are `SSH`. The repository remains `surNameServers/SSH`.

This amendment supersedes the earlier instruction to defer package/application-ID changes until a final name was chosen. GrapheneOS remains a supported/target operating system and its references in technical documentation are intentionally retained. Changing the application ID creates a new Android installation identity: the old package is not updated in place and app-private data is not automatically migrated.


## 13. Cryptography dependency amendment — 2026-12-19

The initial Ed25519 key-management slice uses the pinned Maven artifact `org.bouncycastle:bcprov-jdk18on:1.84` through an explicitly selected Bouncy Castle provider instance. This avoids depending on Android platform Ed25519 availability on API 29–32 while keeping Ed25519 generation, PKCS#8 import, pair verification, and signing on one provider. The SSH keypair remains software-generated/imported; Android Keystore protects the AES-256-GCM wrapping key only. The dependency is distributed under the Bouncy Castle license; retain upstream license notices and review the resolved artifact/transitive dependency metadata before release. A JVM provider smoke test and provider-independent parser tests cover the crypto boundary; Android API/device testing remains required.


## 14. Vault implementation decisions — 2026-12-19

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| How long should the vault remain unlocked after successful authentication? | One minute (superseded by the 2026-12-19 amendment below). | Historical decision; the current session lease is ten minutes in the foreground with immediate screen-off, background, and manual lock.
| Should passwords be stored alongside SSH keys? | Yes. | Password credentials belong in the encrypted vault and are referenced by identities; host records must never contain reusable passwords. |
| How many vaults should an app profile have? | Exactly one vault per independent local app profile. | A profile's vault metadata and Android Keystore wrapping-key alias must be namespaced independently. The default profile's existing storage namespace is preserved for backward compatibility. |
| Should legacy SSH key algorithms remain generatable? | Yes, but only inside a collapsed legacy section below recommended key types, with a specific warning and explicit acknowledgement before generation. | Modern key types remain visible and selected by default. Legacy algorithms must never silently become defaults. DSA is explicitly identified as obsolete and commonly disabled by modern OpenSSH. |
| Which algorithms are recommended by default? | Ed25519 and RSA 3072-bit. | Compatibility-only RSA 2048-bit, ECDSA NIST curves, and DSA 1024-bit are grouped in the collapsed legacy section. The UI explains that server and policy support varies. |

These are product decisions, not a claim that the complete vault lifecycle is implemented. Authentication-bound Keystore access, the ten-minute foreground session lifecycle, passphrase protection, password records, reusable identities, and their security tests remain acceptance requirements for the vault milestone.


## 15. Appearance and navigation implementation decisions — 2026-12-19

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| How should app color profiles work? | Use explicit named profile color roles for the app UI, with Light, Medium, and Dark variants. Do not generate synthetic palettes from a hue wheel or treat terminal palettes as app themes. | The app catalog contains named profiles with actual palette color values mapped into Material roles. Palette provenance/attribution review remains required before release. |
| Should Android wallpaper colors be supported? | Yes, as an opt-in Android system color profile on Android 12 and newer. | Use Material 3's dynamic light/dark color scheme from Android Monet. On older API levels, retain the selected named profile. |
| What does custom theming include? | Editable primary, secondary, tertiary, background, and surface colors. Empty fields inherit from the selected named profile. | Save custom values locally per provisioned app profile. Recalculate foreground colors for custom primary/background/surface roles to preserve readable text; arbitrary combinations still need user/device contrast validation. |
| Which app navigation treatments are available? | Standard, Floating glass, and Compact. | Navigation style is an appearance preference, not a terminal setting. The existing four-position destination model remains unchanged. |
| How should Android Back work? | The Android system Back gesture/button and the app-bar Back arrow use the same stack-pop operation and unsaved-edit guard. | Keep Compose BackHandler at nested destinations and enable Android's OnBackInvoked callback integration. Do not intercept raw edge-swipe touch events. |
| What translucence and glow are in scope? | Use translucent app surfaces over the app's own theme background and restrained profile-colored glow on the app bar/navigation. Keep the activity window opaque. | Do not reveal wallpaper or another app behind a full-screen SSH window, and do not request cross-window blur-behind. Terminal colors remain explicitly out of scope until a terminal renderer exists. |



## 16. Vault workflow and key configuration amendment — 2026-12-19

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| How long should the vault remain unlocked during active foreground use? | Ten minutes from successful authentication. | Use an absolute ten-minute lease, not a sliding inactivity timeout. Show a bold, high-contrast countdown at the top of every scrollable vault page. Lock immediately on screen-off/device lock, app backgrounding, process death, or manual Lock. |
| What happens when the vault navigation entry is selected while locked? | Show Unlock and the encryption-phrase/device-authentication gate. | After successful authentication, go directly to the vault options hub. Reauthentication from a locked subpage also returns to the options hub rather than reopening a sensitive subpage automatically. |
| What is the minimum vault encryption phrase length? | Twenty Unicode code points. | New vault setup and phrase changes enforce 20 Unicode code points. Existing phrases below 20 Unicode code points can authenticate the mandatory upgrade flow only; vault credential access remains blocked until the phrase is changed. |
| Can saved vault identities be assigned to hosts? | Yes, through the host Authentication identity dropdown. | Persist only the identity ID on the host. Do not copy credentials into host records. Historical deletion rule is superseded by section 22: deleting an identity clears its saved-host assignments and preserves the host configurations. |
| What options belong in SSH key generation? | A key comment and algorithm-specific size/curve controls. | RSA 3072–8192 bits in 256-bit increments, with preset chips synchronized to a numeric field; manual edits clear preset selection. Ed25519 remains fixed-size. Legacy RSA 2048, ECDSA curves, and DSA 1024 remain grouped in a single collapsed legacy algorithm dropdown below key options, with warnings and explicit acknowledgement. |
| How should long pages avoid obscuring their last controls? | Provide 112dp of bottom scroll clearance on page lists. | Every app page using a scrollable list must leave enough room below the final control, including the bottom-navigation region. |
| How can combined-mode phrase rotation preserve the device envelope? | Keep a stable device-envelope AAD salt separate from the rotating passphrase KDF salt. | New combined vaults persist the device AAD salt at setup. Existing vaults fall back to their original KDF salt and snapshot it during the first phrase rotation. The device envelope remains unchanged; only the passphrase envelope is re-wrapped. |


## 17. YubiKey FIDO2 implementation amendment — 2026-12-23

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Which Android FIDO2 SDK and transports are selected? | YubiKit Android 3.3.0 low-level CTAP2 APIs over USB HID and NFC ISO 7816/APDU. | Both discovery paths are explicitly user-initiated and foreground-scoped. Do not use browser WebAuthn abstractions for OpenSSH's `ssh:` application identifier. Real-device acceptance remains a release gate. |
| Which credential form is used for OpenSSH? | Non-discoverable FIDO2 credentials (`rk=false`) using the `ssh:` application identifier. | The app must retain the credential handle. Store the handle, OpenSSH public-key blob, algorithm, application identifier, and UV policy only inside the encrypted vault. The private key remains on the YubiKey. Loss of the vault reference requires re-enrollment. |
| How is PIN/user verification handled? | The app never sets, changes, or stores the YubiKey PIN. PIN is supplied for each UV-required operation; enrollment requests `credProtect=3` and verifies the authenticator's returned policy. | Fail closed if PIN/UV, protocol, or credential-protection requirements are unsupported. Never downgrade silently to touch-only. |
| Is YubiKey PIV included? | No. PIV remains a separate deferred capability. | Do not treat PIV as FIDO2 or imply PIV support from this adapter. |
| When may YubiKey support be marked available? | Only after production SSH engine wiring and USB/NFC real-device interoperability tests pass. | The current adapter/enrollment path is implemented, but the capability remains pending until host-trust integration, OpenSSH signature verification, cancellation, detach, touch, PIN/UV, and compatibility tests pass. |


## 18. Multi-engine SSH and live terminal decision — 2026-12-23

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Which SSH engines should the app expose? | Expose all three recommendations: ConnectBot cbssh, SSHJ, and mwiede/JSch. | The user explicitly chose a per-connection engine picker so people can select the engine that works best with their servers and preferences. Do not silently select a different engine after a failure. |
| Which engine is the default? | ConnectBot cbssh. | It is the strongest Android/Kotlin fit and remains the default; the app's YubiKey FIDO2 signer is wired to both cbssh and SSHJ, while mwiede/JSch fails closed. New and migrated host records default to cbssh. |
| Where are engine and KEX preferences stored? | Per saved connection. | Additive SQLite migrations add `engine_id` (default `CBSSH`) and `legacy_kex_enabled` (default false). Changing the engine or KEX policy requires editing the connection and reconnecting; active sessions never change either setting. |
| What does Connect do? | Open a live interactive SSH shell using the saved host, selected engine, and exactly one selected Vault identity. | The connection route uses shared strict host-key trust. Unknown/imported-unverified fingerprints require explicit out-of-band comparison; changed keys fail closed. Authentication never tries another credential or engine. |
| Which authentication and KEX policies are integrated? | Password and Vault software-key authentication on all three engines; YubiKey FIDO2 USB/NFC through cbssh and SSHJ; ML-KEM hybrid KEX required by default. | cbssh/SSHJ are restricted to ML-KEM unless the user explicitly enables classical KEX for that host. JSch refuses the secure default and requires that opt-in. JSch fails closed for FIDO2 identities. PIV remains a separate integration-pending capability and is not implemented. |
| What is the terminal scope of this implementation? | ConnectBot termlib/libvterm Compose terminal above the raw SSH byte-stream contract. | VT/ANSI rendering, keyboard/IME input, scrollback, selection, and PTY resize are integrated. Native ABI packaging and real-device/full-screen TUI acceptance remain release gates. |
| Are the three adapters release verified? | No. They are experimental. | Android build/lint/tests, SSH server interoperability, negotiated algorithm evidence, host-trust negative tests, and YubiKey hardware acceptance must pass before release claims. JSch's lack of hybrid KEX is gated by the implemented per-connection classical-KEX opt-in; that compatibility path still needs build and server validation. |



## 19. Multi-engine runtime hardening amendment — 2026-12-23

The first SSH adapter implementation received a reliability pass before merge:

- Interactive cbssh host-key approval must not be aborted by the library's fixed handshake timeout; `handshakeTimeoutMs` is disabled while the app owns the approval interaction. SSHJ and JSch must also avoid socket read deadlines while waiting for user approval; JSch's TCP connect timeout is isolated in its socket factory.
- Blocking SSHJ/JSch transport, authentication, channel, shell, write, and resize operations execute off the UI thread. Cancellation actively disconnects the owning transport rather than relying only on thread interruption.
- Terminal write/resize failures are contained, surfaced as connection loss, and trigger session cleanup. Disposing the terminal owner closes a session even if its output collector has not yet started. Explicit disconnect cleanup runs in an independent IO scope so navigating away immediately after tapping Disconnect cannot cancel teardown; session ownership is tracked across coroutine result handoff.
- Imported host fingerprints and live callbacks share one canonical host identity format: default port 22 uses the bare hostname, non-default ports use `[host]:port`, and IPv6 with an explicit port must be bracketed.
- Regression tests cover hostname/default-port/custom-port and IPv6 identity normalization, including invalid ports.

These are code-level changes, not verification evidence. Android Gradle build, lint, unit-test execution, SSH server interoperability, negotiated KEX evidence, native terminal ABI checks, and physical YubiKey USB/NFC acceptance remain outstanding. Keep the PR draft until those release gates pass.

## 20. YubiKey PIV integration-gate amendment — 2026-12-24

PIV remains separate from FIDO2 and is not implemented or available. The user clarified that YubiKey USB, NFC, and PIV are each tracked as integration-pending capabilities with their own integration acceptance-test gates. `YUBIKEY_PIV` therefore uses `CapabilityStatus.INTEGRATION_PENDING`, not `DEFERRED`, until its own safe implementation and real-card acceptance tests pass. This policy status is tracking metadata, not evidence of PIV authentication support.


## 21. Terminal, theme, Vault, and YubiKey UX amendment — 2026-12-24

- The terminal page responds to Android IME insets and window resize. While the keyboard is open, it hides the app bar and page header/status/caption chrome so the terminal receives the available height; when the keyboard closes, the surrounding content is restored. The activity uses `adjustResize`.
- Unspecified app text inherits the active theme's `onSurface` color. This centralizes contrast for headings, labels, status text, and security metadata rather than adding local black/white overrides. The SSH keys list uses the consistent “SSH Keys” heading.
- Saved identities are displayed in a collapsed accordion immediately after Create identity. Root Vault unlock returns to the Vault options hub. The Connections security card is placed after the host list, immediately above the local-storage disclosure.
- SSHJ 0.50.0 exposes the raw SSH data to its FIDO2 `SecurityKeySigner`. The app adapts that SPI to its CTAP2 signer, validates the requested credential/application/algorithm and user-verification policy, decodes SSHJ's ECDSA/Ed25519 signature framing, and clears transient credential handles after authentication. Cancellation disconnects SSHJ and cancels the active CTAP2 operation. The connection flow explicitly allows cbssh and SSHJ while rejecting JSch; no engine or credential fallback is introduced.
- FIDO2 real-key USB/NFC acceptance remains outstanding. PIV remains separately tracked as integration pending and is not implemented or available; it must not be represented as part of the FIDO2 implementation.
- These changes are implementation evidence only. Android Gradle build, lint, unit tests, device IME/theme behavior, real SSHJ/cbssh server interoperability, and physical YubiKey acceptance still require CI/device verification.

## 22. Tailscale SSH identities and credential deletion — 2026-12-24

| Question | Recorded answer | Why / implementation consequence |
|---|---|---|
| Can a username-only identity be created? | Yes, as an explicit **Tailscale SSH** authentication method with no stored password or private key. | The host's saved username is used. This mode is for a Tailscale SSH server reached over the active tailnet, where Tailscale authenticates the network peer. It is not a general unauthenticated-SSH fallback. |
| How do the SSH engines authenticate to Tailscale SSH? | Use the documented `username+password` compatibility form with password authentication and a non-secret dummy value. | Tailscale documents this workaround for SSH clients that mishandle successful `none` authentication. The suffix is added only for this explicit identity mode; the saved host username is unchanged. |
| What happens when an identity is deleted while assigned to hosts? | Delete the identity and clear its assignments from saved hosts; retain the host configurations. | Prevent dangling identity references while making deletion effective. The UI confirms that affected hosts will need another identity before connecting. |
| What happens when a password credential is deleted while referenced by identities? | Delete the password and dependent identities, clear those identities from saved hosts, and retain host configurations. | Explicit confirmation communicates the cascade. Credential and identity records are removed together in one vault preference commit; host assignments are cleared first under the shared assignment lock. |
| How are create and saved lists presented? | Keep create forms and saved-item lists in distinct cards; saved lists are collapsed by default. | Avoid mixing entry forms with existing records and make saved items independently expandable. |

The Tailscale compatibility path is based on the official Tailscale SSH documentation: https://tailscale.com/docs/features/tailscale-ssh. Android build, engine/server interoperability, and physical-device acceptance remain required; this decision records implementation intent and code presence, not completed runtime verification.


## 23. Vault identity deletion recovery and Tailscale reader compatibility (2026-12-27)

**Decision:** Before deleting an identity or a password with dependent identities, atomically journal the affected host-to-identity assignments and clear those assignments in the Connections SQLite transaction. Keep the journal until the Vault deletion commits. On failure or after a process restart, restore only assignments whose identities still exist and whose hosts remain unassigned; remove journal entries for identities that were successfully deleted.

**Rationale:** Connections SQLite and Vault SharedPreferences cannot participate in one cross-store transaction. A durable journal closes the process-death window and makes recovery deterministic without overwriting a newer host identity selection. Startup recovery runs only after Vault unlock so the current identity set is authoritative.

**Schema:** Connections database schema v4 adds `identity_assignment_deletion_journal`; the migration is additive and preserves host records.

**Compatibility:** `TAILSCALE_SSH` is a new persisted identity kind. Older app builds that do not recognize it cannot safely read a Vault containing such a record. A rollback must first use a compatible build to remove saved Tailscale SSH identities; this is not a backward-compatible Vault format change.

**Verification:** Added focused unit-test source for the restore-only-existing-identities rule. Android Gradle build, migration test, process-death test, and device acceptance remain pending.


## 27. Keep the identity deletion journal additive without a database version bump (2026-12-28)

This supersedes the earlier PR #30 notes that described a schema v4 bump as the compatibility solution.

- Keep ConnectionsDatabase at user_version 3.
- Create identity_assignment_deletion_journal idempotently in onOpen, and also in onCreate for new databases.
- Existing schema-v3 application builds can open the database and ignore the extra table. They do not invoke an unsupported onDowngrade path because the version number has not increased.
- The current build handles a development/test database already marked v4 by clearing only journal rows when downgrading to v3; host/group/membership data and columns are preserved.
- The journal rows are recovery metadata and must be cleared on any downgrade where the table exists, so a later re-upgrade cannot replay stale host assignments over edits made by an older app.
- Regression coverage opens a database using a historical v3 helper with no onDowngrade override and verifies the hosts remain readable.
- The Vault recovery UI must not treat a superseded host refresh as success. reloadHosts() returns whether its generation published; recovery reconciles the selected host only on true, otherwise surfaces a retryable error.


## 28. Invalidate identity recovery snapshots on legacy host writes (2026-12-28)

- Keeping user_version at 3 avoids breaking installed v3 SQLiteOpenHelper implementations, but means their onDowngrade callback cannot be relied on to clear recovery metadata.
- Create AFTER UPDATE, AFTER INSERT, and AFTER DELETE triggers on hosts. Any host write invalidates a pending journal snapshot for that host, including updates from an older v3 client that does not know the journal table exists.
- Distinguish the deletion coordinator's own assignment-clearing UPDATE using a transaction-scoped per-host write-guard table. The coordinator inserts guard rows before clearing identity_id, then deletes the guard rows in the same transaction. Only that internal update is exempt from journal invalidation.
- Recovery updates are not guarded, so restoring a surviving identity also retires its journal row. Host deletion removes its journal row through the trigger and foreign-key cascade.
- The journal, guard table, and triggers are created idempotently in onOpen; SQLite user_version remains 3.
- Regression coverage simulates a retained database opened by a historical v3 helper, a host save that omits identity_id from its UPDATE, and subsequent current-app recovery. The saved host name remains and the old identity is not restored.

## SSH port-forwarding decisions

- Forwarding uses the already authenticated SSH session and its host-key trust decision. It must not create a second login or bypass the selected identity/engine.
- Local TCP and SOCKS5 listeners are loopback-only. Remote server-side listeners default to localhost; a public bind requires a separate persisted acknowledgement.
- Initial dynamic forwarding is SOCKS5 no-auth CONNECT only. BIND and UDP ASSOCIATE are excluded.
- Forwarding rules are per-host metadata and never contain credentials. Users start and stop them explicitly.


## 15. Scope amendment — defer file transfer (2026-12-30)

The user clarified that file-transfer work is not a current priority. SFTP, FTP, and FTPS implementation and UI are paused while the app's core SSH functionality is completed. The existing unfinished transfer implementation remains preserved on `archive/pr31-file-transfer-2026-12-29`; it must not be restored, expanded, deleted, or surfaced in the app during the current SSH milestone. Normal navigation must hide file-transfer destinations. Dormant preview/source may remain for compatibility and later resumption, but must not be presented as working or available. This is a temporary prioritization decision, not a permanent protocol prohibition. Resume only after the core SSH work is complete and the user explicitly reprioritizes file transfer.
